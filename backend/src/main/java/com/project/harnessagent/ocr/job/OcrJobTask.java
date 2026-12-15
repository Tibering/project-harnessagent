package com.project.harnessagent.ocr.job;

import com.fasterxml.jackson.databind.JsonNode;
import com.project.harnessagent.ocr.client.OcrClient;
import com.project.harnessagent.ocr.error.OcrException;
import com.project.harnessagent.ocr.file.OcrFileReader;
import com.project.harnessagent.ocr.request.OcrRequestFactory;
import com.project.harnessagent.parse.dto.ParseContext;
import com.project.harnessagent.parse.service.ParseResultService;
import java.io.InputStream;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 命令（Command）：把一次 OCR 执行封装成可提交给线程池的任务。
 */
class OcrJobTask implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(OcrJobTask.class);

    private final OcrJob job;
    private final OcrFileReader fileReader;
    private final OcrClient client;
    private final OcrRequestFactory requestFactory;
    private final ParseResultService parseResultService;
    private final String parserVersion;

    OcrJobTask(
            OcrJob job,
            OcrFileReader fileReader,
            OcrClient client,
            OcrRequestFactory requestFactory,
            ParseResultService parseResultService,
            String parserVersion) {
        this.job = job;
        this.fileReader = fileReader;
        this.client = client;
        this.requestFactory = requestFactory;
        this.parseResultService = parseResultService;
        this.parserVersion = parserVersion;
    }

    @Override
    public void run() {
        long startedNanos = System.nanoTime();
        job.setStatus("running");
        job.setStartedAt(OffsetDateTime.now());
        long queuedMs = Duration.between(job.getCreatedAt(), job.getStartedAt()).toMillis();
        log.info("OCR 开始：jobId={}, fileId={}, ext={}, 排队 {} ms",
                job.getId(), job.getFileId(), job.getExt(), queuedMs);
        try {
            if (OffsetDateTime.now().isAfter(job.getDeadline())) {
                throw new OcrException("OCR 任务排队超时");
            }
            byte[] content;
            try (InputStream input = fileReader.open(job.getFileId(), job.getTenantId())) {
                content = input.readAllBytes();
            }
            log.info("OCR 读取完成：jobId={}, bytes={}", job.getId(), content.length);

            JsonNode result = client.infer(requestFactory.create(job.getExt(), content));
            if (!"running".equals(job.getStatus())) {
                log.warn("OCR 结果丢弃：jobId={}, 当前状态={}", job.getId(), job.getStatus());
                return;
            }
            if (OffsetDateTime.now().isAfter(job.getDeadline())) {
                throw new OcrException("OCR 任务超时");
            }
            job.setResult(result);

            try {
                UUID resultId = parseResultService.save(
                        new ParseContext(
                                job.getFileId(),
                                job.getId(),
                                job.getTenantId(),
                                job.getFileName(),
                                job.getExt(),
                                parserVersion),
                        result,
                        content);
                job.setResultId(resultId);
            } catch (RuntimeException ex) {
                job.setError("解析结果保存失败：" + ex.getMessage());
                job.setStatus("failed");
                log.error("OCR 结果落库失败：jobId={}, fileId={}", job.getId(), job.getFileId(), ex);
                return;
            }

            if (!"running".equals(job.getStatus())) {
                log.warn("OCR 结果已保存但任务已被置为 {}：jobId={}", job.getStatus(), job.getId());
                return;
            }
            job.setStatus("succeeded");
            log.info("OCR 完成：jobId={}, fileId={}, resultId={}, 页数={}, block 数={}, 表格数={}, 耗时 {} ms",
                    job.getId(),
                    job.getFileId(),
                    job.getResultId(),
                    pageCount(result),
                    blockCount(result),
                    tableCount(result),
                    elapsedMs(startedNanos));
        } catch (Exception ex) {
            if ("running".equals(job.getStatus())) {
                String message = ex.getMessage() == null || ex.getMessage().isBlank()
                        ? "OCR 失败：" + ex.getClass().getSimpleName()
                        : ex.getMessage();
                job.setError(message);
                job.setStatus("failed");
            }
            log.warn("OCR 失败：jobId={}, fileId={}, 耗时 {} ms, 原因={}",
                    job.getId(), job.getFileId(), elapsedMs(startedNanos), ex.getMessage());
            log.debug("OCR 失败详情：jobId={}", job.getId(), ex);
        } finally {
            job.setFinishedAt(OffsetDateTime.now());
        }
    }

    private static long elapsedMs(long startedNanos) {
        return Duration.ofNanos(System.nanoTime() - startedNanos).toMillis();
    }

    private static int pageCount(JsonNode result) {
        return result.path("result").path("layoutParsingResults").size();
    }

    private static int blockCount(JsonNode result) {
        int count = 0;
        for (JsonNode page : result.path("result").path("layoutParsingResults")) {
            count += page.path("prunedResult").path("parsing_res_list").size();
        }
        return count;
    }

    private static int tableCount(JsonNode result) {
        int count = 0;
        for (JsonNode page : result.path("result").path("layoutParsingResults")) {
            for (JsonNode block : page.path("prunedResult").path("parsing_res_list")) {
                if ("table".equals(block.path("block_label").asText())) {
                    count++;
                }
            }
        }
        return count;
    }
}
