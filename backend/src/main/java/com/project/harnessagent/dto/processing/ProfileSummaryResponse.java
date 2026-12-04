package com.project.harnessagent.dto.processing;

public record ProfileSummaryResponse(
        String code,
        String name,
        int latestRevision,
        String createdAt) {
}
