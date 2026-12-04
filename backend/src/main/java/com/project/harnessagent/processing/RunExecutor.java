package com.project.harnessagent.processing;

import com.project.harnessagent.entity.file.FileChunkEntity;
import com.project.harnessagent.entity.file.FileEntity;
import com.project.harnessagent.entity.processing.ProcessingProfileVersionEntity;
import com.project.harnessagent.entity.processing.ProcessingRunEntity;
import com.project.harnessagent.entity.processing.ProcessingRunItemEntity;
import com.project.harnessagent.mapper.file.FileChunkMapper;
import com.project.harnessagent.mapper.file.FileMapper;
import com.project.harnessagent.mapper.processing.ProcessingProfileVersionMapper;
import com.project.harnessagent.mapper.processing.ProcessingRunItemMapper;
import com.project.harnessagent.mapper.processing.ProcessingRunMapper;
import com.project.harnessagent.processing.config.WorkflowConfig;
import com.project.harnessagent.processing.config.WorkflowConfigParser;
import com.project.harnessagent.processing.config.WorkflowConfigValidator;
import com.project.harnessagent.processing.ocr.OcrParams;
import com.project.harnessagent.storage.FileStorage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 单个运行项的执行器：下载 PDF → 按版本跑处理器 → 原子写入新 generation。
 * 失败按配置的重试次数重试，超过后标记 failed，不影响同批其他文件。
 */
@Component
public class RunExecutor {

    private static final Logger log = LoggerFactory.getLogger(RunExecutor.class);

    private final FileStorage storage;
    private final FileMapper fileMapper;
    private final FileChunkMapper chunkMapper;
    private final ProcessingRunMapper runMapper;
    private final ProcessingRunItemMapper itemMapper;
    private final ProcessingProfileVersionMapper versionMapper;
    private final PdfPipeline pipeline;
    private final WorkflowConfigParser parser;
    private final OcrCacheRepository ocrCache;
    private final TaskExecutor executor;
    private final TransactionTemplate transactionTemplate;

    public RunExecutor(
            FileStorage storage,
            FileMapper fileMapper,
            FileChunkMapper chunkMapper,
            ProcessingRunMapper runMapper,
            ProcessingRunItemMapper itemMapper,
            ProcessingProfileVersionMapper versionMapper,
            PdfPipeline pipeline,
            WorkflowConfigParser parser,
            OcrCacheRepository ocrCache,
            @Qualifier("processingExecutor") TaskExecutor executor,
            TransactionTemplate transactionTemplate) {
        this.storage = storage;
        this.fileMapper = fileMapper;
        this.chunkMapper = chunkMapper;
        this.runMapper = runMapper;
        this.itemMapper = itemMapper;
        this.versionMapper = versionMapper;
        this.pipeline = pipeline;
        this.parser = parser;
        this.ocrCache = ocrCache;
        this.executor = executor;
        this.transactionTemplate = transactionTemplate;
    }

    public void submit(UUID itemId) {
        executor.execute(() -> {
            try {
                execute(itemId);
            } catch (RuntimeException ex) {
                log.error("运行项执行异常：{}", itemId, ex);
            }
        });
    }

    /** 恢复：把残留的 pending / 超时 running 重新投递；超过重试上限的置失败。 */
    public void recover() {
        List<ProcessingRunItemEntity> items = itemMapper.selectRecoverable(
                OffsetDateTime.now().minusMinutes(10), 50);
        for (ProcessingRunItemEntity item : items) {
            if (item.getAttempt() >= item.getMaxAttempts()) {
                itemMapper.markExhausted(item.getId(), "任务超时且已达最大重试次数");
                refreshRun(item.getRunId());
                continue;
            }
            itemMapper.markRetry(item.getId(), "任务中断，重新投递");
            submit(item.getId());
        }
    }

    public void execute(UUID itemId) {
        ProcessingRunItemEntity item = itemMapper.selectById(itemId);
        if (item == null) {
            return;
        }
        ProcessingRunEntity run = runMapper.selectById(item.getRunId());
        if (run == null) {
            return;
        }
        ProcessingProfileVersionEntity version = versionMapper.selectById(run.getProfileVersionId());
        if (version == null) {
            failPermanently(item, "流程版本不存在：" + run.getProfileVersionId());
            return;
        }
        WorkflowConfig config = parser.parse(version.getConfiguration());
        WorkflowConfigValidator.validate(config);

        if (itemMapper.markRunning(itemId, config.stages().initial()) == 0) {
            return;
        }
        FileEntity file = fileMapper.selectById(item.getFileId());
        if (file == null || file.getDeletedAt() != null
                || !item.getTenantId().equals(file.getTenantId())) {
            failPermanently(item, "文件不存在或不可处理");
            return;
        }

        Path temp = null;
        try {
            temp = Files.createTempFile("processing-", ".pdf");
            storage.get(file.getStorageKey(), temp);
            String renderKey = renderKey(version.getId(), file.getContentHash(), config);
            List<String> chunks = pipeline.run(
                    file.getId(),
                    file.getTenantId(),
                    file.getContentHash(),
                    temp,
                    config,
                    renderKey,
                    ocrCache,
                    stage -> itemMapper.updateStage(itemId, stage));
            if (chunks.isEmpty()) {
                throw new IllegalStateException("解析后没有产生分片");
            }
            persist(file, run, item, config, chunks, version.getRevision());
            refreshRun(run.getId());
        } catch (Exception ex) {
            handleFailure(item, ex);
            refreshRun(run.getId());
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (Exception ignored) {
                    // 临时文件清理失败不影响结果
                }
            }
        }
    }

    private void persist(FileEntity file, ProcessingRunEntity run, ProcessingRunItemEntity item,
            WorkflowConfig config, List<String> chunks, int revision) {
        String terminal = config.stages().nodes().stream()
                .filter(WorkflowConfig.Node::terminal)
                .map(WorkflowConfig.Node::id)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("配置缺少终态"));
        transactionTemplate.executeWithoutResult(status -> {
            int generation = chunkMapper.maxGeneration(file.getId()) + 1;
            int index = 0;
            OffsetDateTime now = OffsetDateTime.now();
            for (String content : chunks) {
                index++;
                FileChunkEntity entity = new FileChunkEntity();
                entity.setId(UUID.randomUUID());
                entity.setFileId(file.getId());
                entity.setTenantId(file.getTenantId());
                entity.setGeneration(generation);
                entity.setChunkIndex(index);
                entity.setContent(content);
                entity.setCharCount(content.length());
                entity.setCreatedAt(now);
                chunkMapper.insert(entity);
            }
            fileMapper.updateProcessingStatus(
                    file.getId(), "chunked", null,
                    "profile-" + revision,
                    "pdf-profile-" + revision,
                    run.getCreatedBy());
            itemMapper.markSucceeded(item.getId(), terminal, generation, chunks.size());
        });
    }

    private void handleFailure(ProcessingRunItemEntity item, Exception ex) {
        String reason = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        if (reason.length() > 1000) {
            reason = reason.substring(0, 1000);
        }
        int nextAttempt = item.getAttempt() + 1;
        if (nextAttempt < item.getMaxAttempts()) {
            itemMapper.markRetry(item.getId(), reason);
            submit(item.getId());
            return;
        }
        itemMapper.markExhausted(item.getId(), reason);
        fileMapper.updateProcessingStatus(item.getFileId(), "failed", reason,
                "pdf-profile", "pdf-profile", "pdf-pipeline");
    }

    private void failPermanently(ProcessingRunItemEntity item, String reason) {
        itemMapper.markExhausted(item.getId(), reason);
        refreshRun(item.getRunId());
    }

    public void refreshRun(UUID runId) {
        List<ProcessingRunItemEntity> items = itemMapper.selectByRun(runId);
        int pending = 0;
        int running = 0;
        int succeeded = 0;
        int failed = 0;
        for (ProcessingRunItemEntity item : items) {
            switch (item.getStatus()) {
                case "pending" -> pending++;
                case "running" -> running++;
                case "succeeded" -> succeeded++;
                default -> failed++;
            }
        }
        String status;
        OffsetDateTime finishedAt = null;
        if (pending + running > 0) {
            status = "running";
        } else if (failed == 0) {
            status = "succeeded";
            finishedAt = OffsetDateTime.now();
        } else if (succeeded == 0) {
            status = "failed";
            finishedAt = OffsetDateTime.now();
        } else {
            status = "partial";
            finishedAt = OffsetDateTime.now();
        }
        runMapper.updateStatus(runId, status, finishedAt);
    }

    private String renderKey(UUID versionId, String contentHash, WorkflowConfig config) {
        String ocrMaterial = config.steps().stream()
                .filter(step -> "ollama-ocr".equals(step.handler()))
                .findFirst()
                .map(step -> OcrParams.from(step).cacheKeyMaterial())
                .orElse("no-ocr");
        return Hashes.sha256(versionId + "|" + contentHash + "|" + ocrMaterial);
    }
}
