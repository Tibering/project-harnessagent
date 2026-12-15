package com.project.harnessagent.parse.dto;

public record ParseResultView(
        String id,
        String fileId,
        String fileName,
        String ext,
        String jobId,
        int generation,
        int pageCount,
        int blockCount,
        int tableCount,
        int formulaCount,
        int imageCount,
        String parserVersion,
        String createdAt) {
}
