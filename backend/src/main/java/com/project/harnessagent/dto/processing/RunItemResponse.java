package com.project.harnessagent.dto.processing;

import java.util.List;

public record RunItemResponse(
        String fileId,
        String fileName,
        String status,
        String stage,
        int attempt,
        int maxAttempts,
        Integer generation,
        Integer chunkCount,
        String failureReason) {
}
