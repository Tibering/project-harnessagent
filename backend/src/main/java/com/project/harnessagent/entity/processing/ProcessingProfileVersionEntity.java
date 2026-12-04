package com.project.harnessagent.entity.processing;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** processing_profile_version：方案版本，configuration 为完整 JSON，发布后不可改。 */
@Getter
@Setter
@TableName("processing_profile_version")
public class ProcessingProfileVersionEntity {

    @TableId(type = IdType.INPUT)
    private UUID id;

    private UUID profileId;

    private int revision;

    private String configuration;

    private String checksum;

    private String createdBy;

    private OffsetDateTime createdAt;
}
