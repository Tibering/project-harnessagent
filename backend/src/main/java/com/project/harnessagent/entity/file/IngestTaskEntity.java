package com.project.harnessagent.entity.file;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** ingest_task 表；任务消费在下一阶段接入。 */
@Getter
@Setter
@TableName("ingest_task")
public class IngestTaskEntity {

    @TableId(type = IdType.INPUT)
    private UUID id;

    private UUID fileId;

    private String tenantId;

    private int generation;

    private String type;

    private String status;

    private int attempt;

    private int maxAttempts;

    private String errorMessage;

    private OffsetDateTime startedAt;

    private OffsetDateTime finishedAt;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}
