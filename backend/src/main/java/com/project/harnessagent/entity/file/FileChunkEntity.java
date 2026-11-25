package com.project.harnessagent.entity.file;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** file_chunk 表；本阶段只读与清理，分片写入在下一阶段接入。 */
@Getter
@Setter
@TableName("file_chunk")
public class FileChunkEntity {

    @TableId(type = IdType.INPUT)
    private UUID id;

    private UUID fileId;

    private String tenantId;

    private int generation;

    private int chunkIndex;

    private String content;

    private int charCount;

    private Integer tokenCount;

    private String embeddingModel;

    private Integer embeddingDim;

    private OffsetDateTime createdAt;

    private OffsetDateTime deletedAt;
}
