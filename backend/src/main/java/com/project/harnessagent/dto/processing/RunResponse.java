package com.project.harnessagent.dto.processing;

import java.util.List;

public record RunResponse(
        String id,
        String status,
        String profileCode,
        int revision,
        int fileCount,
        long totalBytes,
        String createdAt,
        String finishedAt,
        List<RunItemResponse> items) {
}
