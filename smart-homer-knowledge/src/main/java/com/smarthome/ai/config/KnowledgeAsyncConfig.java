package com.smarthome.ai.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

@Configuration
@EnableAsync
public class KnowledgeAsyncConfig {

    @Bean("knowledgeIngestExecutor")
    public Executor knowledgeIngestExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(2);
        // 核心 1 线程；队列满 8 个后，后续任务才创建第 2 个线程
        executor.setQueueCapacity(8);
        executor.setThreadNamePrefix("knowledge-ingest-");
        executor.initialize();
        return executor;
    }
}
