package com.project.harnessagent.config;

import com.baomidou.mybatisplus.autoconfigure.ConfigurationCustomizer;
import com.project.harnessagent.service.file.FileReferenceProvider;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration
public class FileModuleConfig {

    /** 知识库模块接入前，引用数恒为 0（D-04 的删除拦截因此不会触发）。 */
    @Bean
    FileReferenceProvider fileReferenceProvider() {
        return FileReferenceProvider.noop();
    }

    @Bean
    TransactionTemplate transactionTemplate(PlatformTransactionManager manager) {
        return new TransactionTemplate(manager);
    }

    @Bean
    ConfigurationCustomizer uuidTypeHandlerCustomizer() {
        return configuration -> configuration.getTypeHandlerRegistry()
                .register(UUID.class, new UuidTypeHandler());
    }
}
