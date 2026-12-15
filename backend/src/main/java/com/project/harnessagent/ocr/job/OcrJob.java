package com.project.harnessagent.ocr.job;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 进程内 OCR 任务；重启即丢，符合当前不落库的 MVP 约束。 */
class OcrJob {

    private final UUID id;
    private final UUID fileId;
    private final String tenantId;
    private final String fileName;
    private final String ext;
    private final OffsetDateTime createdAt;
    private final OffsetDateTime deadline;

    private volatile String status = "queued";
    private volatile UUID resultId;
    private volatile JsonNode result;
    private volatile String error;
    private volatile OffsetDateTime startedAt;
    private volatile OffsetDateTime finishedAt;

    OcrJob(
            UUID id,
            UUID fileId,
            String tenantId,
            String fileName,
            String ext,
            OffsetDateTime createdAt,
            OffsetDateTime deadline) {
        this.id = id;
        this.fileId = fileId;
        this.tenantId = tenantId;
        this.fileName = fileName;
        this.ext = ext;
        this.createdAt = createdAt;
        this.deadline = deadline;
    }

    UUID getId() {
        return id;
    }

    UUID getFileId() {
        return fileId;
    }

    String getTenantId() {
        return tenantId;
    }

    String getFileName() {
        return fileName;
    }

    String getExt() {
        return ext;
    }

    OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    OffsetDateTime getDeadline() {
        return deadline;
    }

    String getStatus() {
        return status;
    }

    UUID getResultId() {
        return resultId;
    }

    void setResultId(UUID resultId) {
        this.resultId = resultId;
    }

    void setStatus(String status) {
        this.status = status;
    }

    JsonNode getResult() {
        return result;
    }

    void setResult(JsonNode result) {
        this.result = result;
    }

    String getError() {
        return error;
    }

    void setError(String error) {
        this.error = error;
    }

    OffsetDateTime getStartedAt() {
        return startedAt;
    }

    void setStartedAt(OffsetDateTime startedAt) {
        this.startedAt = startedAt;
    }

    OffsetDateTime getFinishedAt() {
        return finishedAt;
    }

    void setFinishedAt(OffsetDateTime finishedAt) {
        this.finishedAt = finishedAt;
    }

    boolean isTerminal() {
        return "succeeded".equals(status) || "failed".equals(status);
    }
}
