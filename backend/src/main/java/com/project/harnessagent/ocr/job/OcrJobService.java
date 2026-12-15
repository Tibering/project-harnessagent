package com.project.harnessagent.ocr.job;

import com.project.harnessagent.ocr.client.OcrClient;
import com.project.harnessagent.ocr.config.OcrProperties;
import com.project.harnessagent.ocr.dto.OcrJobView;
import com.project.harnessagent.ocr.file.OcrFileReader;
import com.project.harnessagent.ocr.request.OcrRequestFactory;
import com.project.harnessagent.config.FileStorageProperties;
import com.project.harnessagent.parse.service.ParseResultService;

import com.project.harnessagent.exception.BizException;
import com.project.harnessagent.exception.ErrorCode;
import com.project.harnessagent.service.file.FileTimes;
import com.project.harnessagent.service.file.TenantContext;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * OCR 任务编排：进程内队列 + 固定并发 + 超时兜底，状态不落库。
 * 执行细节交给命令对象 {@link OcrJobTask}。
 */
@Service
public class OcrJobService {

    private static final Logger log = LoggerFactory.getLogger(OcrJobService.class);

    private final OcrFileReader fileReader;
    private final OcrClient client;
    private final OcrRequestFactory requestFactory;
    private final OcrProperties properties;
    private final FileStorageProperties fileProperties;
    private final ParseResultService parseResultService;
    private final TenantContext tenantContext;
    private final ThreadPoolExecutor executor;
    private final ConcurrentHashMap<UUID, OcrJob> jobs = new ConcurrentHashMap<>();

    public OcrJobService(
            OcrFileReader fileReader,
            OcrClient client,
            OcrRequestFactory requestFactory,
            OcrProperties properties,
            FileStorageProperties fileProperties,
            ParseResultService parseResultService,
            TenantContext tenantContext) {
        this.fileReader = fileReader;
        this.client = client;
        this.requestFactory = requestFactory;
        this.properties = properties;
        this.fileProperties = fileProperties;
        this.parseResultService = parseResultService;
        this.tenantContext = tenantContext;
        AtomicInteger sequence = new AtomicInteger();
        this.executor = new ThreadPoolExecutor(
                Math.max(1, properties.getMaxConcurrency()),
                Math.max(1, properties.getMaxConcurrency()),
                60L,
                TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(Math.max(1, properties.getQueueCapacity())),
                runnable -> {
                    Thread thread = new Thread(runnable, "ocr-worker-" + sequence.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.AbortPolicy());
        this.executor.allowCoreThreadTimeOut(true);
    }

    public OcrJobView submit(UUID fileId) {
        if (!properties.isEnabled()) {
            throw new BizException(ErrorCode.CONFLICT, "OCR 能力未启用");
        }
        String tenantId = tenantContext.tenantId();
        OcrFileReader.OcrFile file = fileReader.meta(fileId, tenantId);
        OffsetDateTime now = OffsetDateTime.now();
        OcrJob job = new OcrJob(
                UUID.randomUUID(),
                fileId,
                tenantId,
                file.fileName(),
                file.ext(),
                now,
                now.plus(properties.getJobTimeout()));
        jobs.put(job.getId(), job);
        log.info("OCR 提交：jobId={}, fileId={}, fileName={}, ext={}, tenant={}",
                job.getId(), fileId, file.fileName(), file.ext(), tenantId);
        try {
            executor.execute(new OcrJobTask(
                    job,
                    fileReader,
                    client,
                    requestFactory,
                    parseResultService,
                    fileProperties.getParserVersion()));
        } catch (RejectedExecutionException ex) {
            jobs.remove(job.getId());
            log.warn("OCR 队列已满，拒绝任务：fileId={}, queueCapacity={}",
                    fileId, properties.getQueueCapacity());
            throw new BizException(ErrorCode.RATE_LIMITED, "OCR 队列已满，请稍后重试");
        }
        return view(job);
    }

    public OcrJobView job(UUID jobId) {
        OcrJob job = jobs.get(jobId);
        if (job == null || !job.getTenantId().equals(tenantContext.tenantId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "OCR 任务不存在或已过期");
        }
        return view(job);
    }

    /** 兜底：worker 卡在上游时也要让轮询方拿到终态。 */
    @Scheduled(fixedDelayString = "60000")
    public void sweepTimeouts() {
        OffsetDateTime now = OffsetDateTime.now();
        for (OcrJob job : jobs.values()) {
            if (!job.isTerminal() && now.isAfter(job.getDeadline())) {
                job.setError("OCR 任务超时（超过 " + properties.getJobTimeout().toMinutes() + " 分钟）");
                job.setStatus("failed");
                job.setFinishedAt(now);
                log.warn("OCR 超时回收：jobId={}, fileId={}, 创建于={}",
                        job.getId(), job.getFileId(), job.getCreatedAt());
            }
        }
    }

    @Scheduled(fixedDelayString = "600000")
    public void purgeExpired() {
        OffsetDateTime cutoff = OffsetDateTime.now().minus(properties.getRetention());
        int before = jobs.size();
        jobs.entrySet().removeIf(entry -> {
            OffsetDateTime finishedAt = entry.getValue().getFinishedAt();
            return finishedAt != null && finishedAt.isBefore(cutoff);
        });
        int removed = before - jobs.size();
        if (removed > 0) {
            log.info("OCR 任务清理：移除 {} 条终态任务，剩余 {} 条", removed, jobs.size());
        }
    }

    private OcrJobView view(OcrJob job) {
        return new OcrJobView(
                job.getId().toString(),
                job.getFileId().toString(),
                job.getFileName(),
                job.getExt(),
                job.getStatus(),
                job.getResultId() == null ? null : job.getResultId().toString(),
                job.getResult(),
                job.getError(),
                FileTimes.format(job.getCreatedAt()),
                FileTimes.format(job.getStartedAt()),
                FileTimes.format(job.getFinishedAt()));
    }
}
