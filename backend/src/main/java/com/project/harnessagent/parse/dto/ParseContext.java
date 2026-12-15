package com.project.harnessagent.parse.dto;

import java.util.UUID;

/** 一次解析落库所需的上下文，避免 OcrJob 泄漏到解析服务。 */
public record ParseContext(
        UUID fileId,
        UUID jobId,
        String tenantId,
        String fileName,
        String ext,
        String parserVersion) {
}
