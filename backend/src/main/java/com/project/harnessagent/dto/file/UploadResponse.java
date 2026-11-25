package com.project.harnessagent.dto.file;

/** 上传结果；去重命中时 deduplicated=true，文件字段为已存在的记录（D-25）。 */
public record UploadResponse(FileResponse file, boolean deduplicated) {
}
