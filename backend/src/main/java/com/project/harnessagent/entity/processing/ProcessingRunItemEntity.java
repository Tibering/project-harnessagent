package com.project.harnessagent.entity.processing;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** processing_run_item：运行内单个文件的状态与结果。 */
@Getter
@Setter
@TableName("processing_run_item")
public class ProcessingRunItemEntity {

    @TableId(type = IdType.INPUT)
    private UUID id;

    private UUID runId;

    private String tenantId;

    private UUID fileId;

    private String status;

    private String stage;

    private int attempt;

    private int maxAttempts;

    private Integer generation;

    private Integer chunkCount;

    private String failureReason;

    private OffsetDateTime startedAt;

    private OffsetDateTime finishedAt;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}
