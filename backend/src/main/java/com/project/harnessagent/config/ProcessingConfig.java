package com.project.harnessagent.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * PDF 处理线程池：并发与队列都显式配置，避免未知量级下的无界排队。
 */
@Configuration
public class ProcessingConfig {

    @Bean("processingExecutor")
    public TaskExecutor processingExecutor(
            @Value("${harness.processing.worker-count:2}") int workers,
            @Value("${harness.processing.queue-capacity:100}") int queueCapacity) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(workers);
        executor.setMaxPoolSize(workers);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix("pdf-processing-");
        executor.initialize();
        return executor;
    }
}
