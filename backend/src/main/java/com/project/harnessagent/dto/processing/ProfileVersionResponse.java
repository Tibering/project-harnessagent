package com.project.harnessagent.dto.processing;

public record ProfileVersionResponse(
        String code,
        int revision,
        String checksum,
        String configuration,
        String createdAt,
        String createdBy) {
}
