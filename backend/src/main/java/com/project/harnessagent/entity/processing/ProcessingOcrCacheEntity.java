package com.project.harnessagent.entity.processing;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** processing_ocr_cache：OCR 中间结果，保证重跑同输入不重新请求模型。 */
@Getter
@Setter
@TableName("processing_ocr_cache")
public class ProcessingOcrCacheEntity {

    @TableId(type = IdType.INPUT)
    private UUID id;

    private String tenantId;

    private UUID fileId;

    private int pageNo;

    private String contentHash;

    private String renderKey;

    private String content;

    private OffsetDateTime createdAt;
}
