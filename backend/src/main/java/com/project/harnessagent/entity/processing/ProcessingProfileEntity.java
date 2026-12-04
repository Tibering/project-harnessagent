package com.project.harnessagent.entity.processing;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** processing_profile：按租户管理的 PDF 处理方案。 */
@Getter
@Setter
@TableName("processing_profile")
public class ProcessingProfileEntity {

    @TableId(type = IdType.INPUT)
    private UUID id;

    private String tenantId;

    private String code;

    private String name;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}
