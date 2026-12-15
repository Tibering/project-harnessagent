package com.project.harnessagent.ocr.dto;

import com.fasterxml.jackson.databind.JsonNode;

/** OCR 任务视图；result 是上游 /ocr 的完整 JSON，原样透传。 */
public record OcrJobView(
        String jobId,
        String fileId,
        String fileName,
        String ext,
        String status,
        String resultId,
        JsonNode result,
        String error,
        String createdAt,
        String startedAt,
        String finishedAt) {
}
