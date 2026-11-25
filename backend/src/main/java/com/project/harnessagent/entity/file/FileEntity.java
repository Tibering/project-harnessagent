package com.project.harnessagent.entity.file;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** file 表（见 docs/db/file/schema.sql）。 */
@Getter
@Setter
@TableName("file")
public class FileEntity {

    @TableId(type = IdType.INPUT)
    private UUID id;

    private String tenantId;

    private String name;

    private String ext;

    private String mime;

    private long sizeBytes;

    private String contentHash;

    private String storageKey;

    private String status;

    private int activeChunkGeneration;

    private UUID uploaderId;

    private String uploaderName;

    private String lastOperatorName;

    private OffsetDateTime lastOperatedAt;

    private String chunkSpecVersion;

    private String parserVersion;

    private String failureReason;

    private String embeddingModel;

    private Integer embeddingDim;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;

    private OffsetDateTime deletedAt;
}
