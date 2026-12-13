package com.project.harnessagent.ocr.config;

import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * OCR 上游（PaddleX serving）调用参数。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "harness.ocr")
public class OcrProperties {

    /** 关闭后提交接口直接拒绝。 */
    private boolean enabled = true;

    /** PaddleX serving 地址，默认走 PP-StructureV3 的 /layout-parsing。 */
    private String baseUrl = "http://127.0.0.1:8080";

    private String path = "/layout-parsing";

    private Duration connectTimeout = Duration.ofSeconds(3);

    /** 单次上游调用的响应超时；V3 整份 PDF 可能跑十几分钟。 */
    private Duration requestTimeout = Duration.ofMinutes(15);

    /** 任务从创建到完成的总时限。 */
    private Duration jobTimeout = Duration.ofMinutes(30);

    /** V3 调用很重，超时重试多半只是翻倍等待，默认不重试。 */
    private int maxRetries = 0;

    /** 同时调用上游的并发数；V3 CPU 上建议 1。 */
    private int maxConcurrency = 1;

    private int queueCapacity = 20;

    /** 终态任务在内存里保留多久。 */
    private Duration retention = Duration.ofHours(1);
}
