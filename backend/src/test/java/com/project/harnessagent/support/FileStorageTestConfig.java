package com.project.harnessagent.support;

import com.project.harnessagent.storage.FileStorage;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class FileStorageTestConfig {

    @Bean
    @Primary
    FileStorage inMemoryFileStorage() {
        return new InMemoryFileStorage();
    }
}
