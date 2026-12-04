package com.project.harnessagent.processing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 启动与定时恢复：把中断的运行项重新投递或按重试上限置失败。 */
@Component
@ConditionalOnProperty(name = "harness.processing.jobs-enabled",
        havingValue = "true", matchIfMissing = true)
public class ProcessingJobs {

    private static final Logger log = LoggerFactory.getLogger(ProcessingJobs.class);

    private final RunExecutor runExecutor;

    public ProcessingJobs(RunExecutor runExecutor) {
        this.runExecutor = runExecutor;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        recover("启动");
    }

    @Scheduled(fixedDelay = 60_000)
    public void periodic() {
        recover("定时");
    }

    private void recover(String trigger) {
        try {
            runExecutor.recover();
        } catch (RuntimeException ex) {
            log.warn("{}恢复 PDF 处理任务失败", trigger, ex);
        }
    }
}
