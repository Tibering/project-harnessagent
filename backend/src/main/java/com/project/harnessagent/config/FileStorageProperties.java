package com.project.harnessagent.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 文件管理域的运行参数，见 docs/design/file-management.md。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "harness.file")
public class FileStorageProperties {

    /** 存储实现：minio；测试里用 memory 关掉真实实现。 */
    private String storage = "minio";

    private long maxBytes = 20L * 1024 * 1024;

    private int uploadConcurrency = 4;

    private int retentionDays = 30;

    private boolean jobsEnabled = true;

    private String chunkSpecVersion = "para500-overlap50-punct-v1";

    private String parserVersion = "tika-2.9.2/pdfbox-2.0.31";

    private Minio minio = new Minio();

    @Getter
    @Setter
    public static class Minio {

        private String endpoint = "http://localhost:9000";

        private String accessKey = "harness";

        private String secretKey = "harness123";

        private String bucket = "harness-files";
    }
}
