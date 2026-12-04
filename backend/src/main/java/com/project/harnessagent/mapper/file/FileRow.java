package com.project.harnessagent.mapper.file;

import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** 列表聚合行：file 元数据 + 最新批次分片数。 */
@Getter
@Setter
public class FileRow {

    private UUID id;

    private String name;

    private String ext;

    private long sizeBytes;

    private String status;

    private String uploaderName;

    private String lastOperatorName;

    private OffsetDateTime lastOperatedAt;

    private OffsetDateTime createdAt;

    private OffsetDateTime deletedAt;

    private int chunkCount;
}
