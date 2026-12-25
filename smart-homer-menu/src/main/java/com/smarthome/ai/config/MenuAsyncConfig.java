package com.smarthome.ai.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

@Configuration
@EnableAsync
public class MenuAsyncConfig {

    @Bean("menuImageExecutor")
    public Executor menuImageExecutor(MenuProperties menuProperties) {
        int concurrency = Math.max(1, menuProperties.getImageConcurrency());
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(concurrency);
        executor.setMaxPoolSize(concurrency);
        // 单本菜单可能上百道菜，队列要能容纳整批任务，避免批量补图抛 TaskRejectedException
        executor.setQueueCapacity(1000);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.setThreadNamePrefix("menu-image-");
        executor.initialize();
        return executor;
    }
}
