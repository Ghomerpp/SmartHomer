package com.smarthome.ai.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;

@Configuration
public class PreferenceQueueConfig {

    @Bean("preferenceExtractionExecutor")
    public ThreadPoolTaskExecutor preferenceExtractionExecutor(PreferenceQueueProperties properties) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(Math.max(1, properties.getThreadCore()));
        executor.setMaxPoolSize(Math.max(properties.getThreadCore(), properties.getThreadMax()));
        executor.setQueueCapacity(Math.max(1, properties.getQueueCapacity()));
        executor.setThreadNamePrefix("pref-extract-");
        // 队列满时由调用线程执行，形成背压，避免消息堆积或任务丢失
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        return executor;
    }

    @Bean("preferenceModelSemaphore")
    public Semaphore preferenceModelSemaphore(PreferenceQueueProperties properties) {
        return new Semaphore(Math.max(1, properties.getModelConcurrency()), true);
    }
}
