package com.project.harnessagent.processing;

import com.project.harnessagent.dto.processing.RunCreateRequest;
import com.project.harnessagent.dto.processing.RunItemResponse;
import com.project.harnessagent.dto.processing.RunResponse;
import com.project.harnessagent.entity.file.FileEntity;
import com.project.harnessagent.entity.processing.ProcessingProfileVersionEntity;
import com.project.harnessagent.entity.processing.ProcessingRunEntity;
import com.project.harnessagent.entity.processing.ProcessingRunItemEntity;
import com.project.harnessagent.exception.BizException;
import com.project.harnessagent.exception.ErrorCode;
import com.project.harnessagent.mapper.file.FileMapper;
import com.project.harnessagent.mapper.processing.ProcessingRunItemMapper;
import com.project.harnessagent.mapper.processing.ProcessingRunMapper;
import com.project.harnessagent.processing.ProfileService.ResolvedProfile;
import com.project.harnessagent.service.file.FileTimes;
import com.project.harnessagent.service.file.TenantContext;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 批次创建与查询：校验租户、PDF 类型、批次体积上限，然后为每个文件建独立运行项。
 */
@Service
public class RunService {

    private final ProfileService profileService;
    private final FileMapper fileMapper;
    private final ProcessingRunMapper runMapper;
    private final ProcessingRunItemMapper itemMapper;
    private final RunExecutor runExecutor;
    private final TenantContext tenantContext;
    private final TransactionTemplate transactionTemplate;

    public RunService(
            ProfileService profileService,
            FileMapper fileMapper,
            ProcessingRunMapper runMapper,
            ProcessingRunItemMapper itemMapper,
            RunExecutor runExecutor,
            TenantContext tenantContext,
            TransactionTemplate transactionTemplate) {
        this.profileService = profileService;
        this.fileMapper = fileMapper;
        this.runMapper = runMapper;
        this.itemMapper = itemMapper;
        this.runExecutor = runExecutor;
        this.tenantContext = tenantContext;
        this.transactionTemplate = transactionTemplate;
    }

    public RunResponse create(RunCreateRequest request) {
        ResolvedProfile resolved = profileService.resolve(
                request.profileCode(), request.revision());
        String tenantId = tenantContext.tenantId();

        List<UUID> fileIds = parseIds(request.fileIds());
        List<FileEntity> files = new ArrayList<>(fileIds.size());
        long totalBytes = 0;
        for (UUID fileId : fileIds) {
            FileEntity file = fileMapper.selectById(fileId);
            if (file == null || !tenantId.equals(file.getTenantId())
                    || file.getDeletedAt() != null) {
                throw new BizException(ErrorCode.NOT_FOUND, "文件不存在：" + fileId);
            }
            if (!"pdf".equalsIgnoreCase(file.getExt())) {
                throw new BizException(ErrorCode.FILE_TYPE_UNSUPPORTED,
                        "本期只处理 PDF：" + file.getName());
            }
            totalBytes += file.getSizeBytes();
            files.add(file);
        }
        long limit = resolved.config().limits().batchBytes();
        if (totalBytes > limit) {
            throw new BizException(ErrorCode.FILE_TOO_LARGE,
                    "批次累计体积 " + totalBytes + " 字节，超过上限 " + limit + " 字节");
        }

        ProcessingRunEntity run = new ProcessingRunEntity();
        run.setId(UUID.randomUUID());
        run.setTenantId(tenantId);
        run.setProfileVersionId(resolved.version().getId());
        run.setFileCount(files.size());
        run.setTotalBytes(totalBytes);
        run.setStatus("pending");
        run.setCreatedBy(tenantContext.operatorName());
        OffsetDateTime now = OffsetDateTime.now();
        run.setCreatedAt(now);
        run.setUpdatedAt(now);

        List<ProcessingRunItemEntity> items = new ArrayList<>(files.size());
        for (FileEntity file : files) {
            ProcessingRunItemEntity item = new ProcessingRunItemEntity();
            item.setId(UUID.randomUUID());
            item.setRunId(run.getId());
            item.setTenantId(tenantId);
            item.setFileId(file.getId());
            item.setStatus("pending");
            item.setAttempt(0);
            item.setMaxAttempts(resolved.config().limits().maxAttempts());
            item.setCreatedAt(now);
            item.setUpdatedAt(now);
            items.add(item);
        }

        transactionTemplate.executeWithoutResult(status -> {
            runMapper.insert(run);
            for (ProcessingRunItemEntity item : items) {
                itemMapper.insert(item);
            }
        });
        for (ProcessingRunItemEntity item : items) {
            runExecutor.submit(item.getId());
        }
        return status(run.getId());
    }

    public RunResponse status(UUID runId) {
        ProcessingRunEntity run = runMapper.selectById(runId);
        if (run == null || !tenantContext.tenantId().equals(run.getTenantId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "运行不存在：" + runId);
        }
        ProcessingProfileVersionEntity version =
                profileService.versionEntity(run.getProfileVersionId());
        Map<UUID, String> names = new LinkedHashMap<>();
        List<ProcessingRunItemEntity> items = itemMapper.selectByRun(runId);
        Set<UUID> fileIds = new HashSet<>();
        for (ProcessingRunItemEntity item : items) {
            fileIds.add(item.getFileId());
        }
        if (!fileIds.isEmpty()) {
            for (FileEntity file : fileMapper.selectBatchIds(fileIds)) {
                names.put(file.getId(), file.getName());
            }
        }
        List<RunItemResponse> itemResponses = new ArrayList<>(items.size());
        for (ProcessingRunItemEntity item : items) {
            itemResponses.add(new RunItemResponse(
                    item.getFileId().toString(),
                    names.get(item.getFileId()),
                    item.getStatus(),
                    item.getStage(),
                    item.getAttempt(),
                    item.getMaxAttempts(),
                    item.getGeneration(),
                    item.getChunkCount(),
                    item.getFailureReason()));
        }
        return new RunResponse(
                run.getId().toString(),
                run.getStatus(),
                profileService.codeOf(version.getProfileId()),
                version.getRevision(),
                run.getFileCount(),
                run.getTotalBytes(),
                FileTimes.format(run.getCreatedAt()),
                FileTimes.format(run.getFinishedAt()),
                itemResponses);
    }

    private List<UUID> parseIds(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            throw new BizException(ErrorCode.VALIDATION_FAILED, "fileIds 不能为空");
        }
        List<UUID> ids = new ArrayList<>(raw.size());
        Set<UUID> seen = new HashSet<>();
        for (String value : raw) {
            UUID id;
            try {
                id = UUID.fromString(value);
            } catch (IllegalArgumentException ex) {
                throw new BizException(ErrorCode.VALIDATION_FAILED, "文件 ID 格式不正确：" + value);
            }
            if (!seen.add(id)) {
                throw new BizException(ErrorCode.VALIDATION_FAILED, "文件 ID 重复：" + value);
            }
            ids.add(id);
        }
        return ids;
    }
}
