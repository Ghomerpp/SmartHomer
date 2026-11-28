package com.smarthome.ai.config;

import okhttp3.ConnectionPool;
import okhttp3.OkHttpClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

@Configuration
public class WeatherConfig {

    private static final Logger log = LoggerFactory.getLogger(WeatherConfig.class);

    @Bean
    public OkHttpClient weatherHttpClient(WeatherProperties properties) {
        log.info("初始化天气 HTTP 客户端: baseUrl={}, cacheHours={}",
                properties.getBaseUrl(), properties.getCacheHours());
        return new OkHttpClient.Builder()
                .connectTimeout(properties.getConnectTimeout())
                .readTimeout(properties.getReadTimeout())
                .connectionPool(new ConnectionPool(5, 5, TimeUnit.MINUTES))
                .retryOnConnectionFailure(true)
                .build();
    }
}
