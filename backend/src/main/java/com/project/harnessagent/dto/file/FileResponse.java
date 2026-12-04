package com.project.harnessagent.dto.file;

import java.util.List;

/** 列表与详情共用的文件视图，字段名与前端 mock 对齐。 */
public record FileResponse(
        String id,
        String name,
        String type,
        long sizeBytes,
        String uploader,
        String status,
        int references,
        List<String> referencedBy,
        int chunkCount,
        String createdAt,
        String lastOperator,
        String lastOperatedAt,
        String deletedAt,
        String failureReason) {
}
