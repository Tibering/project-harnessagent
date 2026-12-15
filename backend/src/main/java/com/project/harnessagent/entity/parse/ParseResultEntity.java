package com.project.harnessagent.entity.parse;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** parse_result 表；产物 key 指向 MinIO。 */
@Getter
@Setter
@TableName("document_parse_result")
public class ParseResultEntity {

    @TableId(type = IdType.INPUT)
    private UUID id;

    private UUID fileId;

    private String tenantId;

    private UUID jobId;

    private int generation;

    private String status;

    private String resultKey;

    private String manifestKey;

    private int pageCount;

    private int blockCount;

    private int tableCount;

    private int formulaCount;

    private int imageCount;

    private String parserVersion;

    private String schemaVersion;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;

    private OffsetDateTime deletedAt;
}
