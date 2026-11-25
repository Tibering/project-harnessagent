package com.project.harnessagent.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 启动自检（D-32）：存储不可用直接拒启，不把问题拖到第一次上传。
 */
@Component
public class StorageStartupChecker implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StorageStartupChecker.class);

    private final FileStorage storage;

    public StorageStartupChecker(FileStorage storage) {
        this.storage = storage;
    }

    @Override
    public void run(ApplicationArguments args) {
        storage.ensureBucket();
        log.info("file storage ready");
    }
}
