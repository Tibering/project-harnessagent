package com.project.harnessagent.service.file;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 回收站清理与桶对账（R-014 / R-021）。多副本部署前要换分布式锁，见 spec 风险项。
 */
@Component
@ConditionalOnProperty(name = "harness.file.jobs-enabled", havingValue = "true", matchIfMissing = true)
public class FileJobs {

    private static final Logger log = LoggerFactory.getLogger(FileJobs.class);

    private final FileService fileService;

    public FileJobs(FileService fileService) {
        this.fileService = fileService;
    }

    @Scheduled(cron = "0 0 3 * * *", zone = "Asia/Shanghai")
    public void purgeExpiredDaily() {
        int removed = fileService.purgeExpired();
        log.info("回收站清理完成，处理 {} 条", removed);
    }

    @Scheduled(cron = "0 30 3 * * *", zone = "Asia/Shanghai")
    public void sweepOrphansDaily() {
        int removed = fileService.sweepOrphanObjects();
        log.info("MinIO 孤儿对象清理完成，删除 {} 个", removed);
    }
}
