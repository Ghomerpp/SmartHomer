package com.smarthome.ai.config;

import okhttp3.ConnectionPool;
import okhttp3.OkHttpClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

import java.util.concurrent.TimeUnit;

@Configuration
public class HomeAssistantConfig {

    private static final Logger log = LoggerFactory.getLogger(HomeAssistantConfig.class);

    @Bean
    public OkHttpClient homeAssistantHttpClient(HomeAssistantProperties properties) {
        log.info("初始化 Home Assistant HTTP 客户端: baseUrl={}, connectTimeout={}, readTimeout={}",
                properties.getBaseUrl(), properties.getConnectTimeout(), properties.getReadTimeout());
        if (!StringUtils.hasText(properties.getToken())) {
            log.warn("Home Assistant Token 未配置，设备控制将不可用");
        }
        return new OkHttpClient.Builder()
                .connectTimeout(properties.getConnectTimeout())
                .readTimeout(properties.getReadTimeout())
                .writeTimeout(properties.getReadTimeout())
                .connectionPool(new ConnectionPool(10, 5, TimeUnit.MINUTES))
                .retryOnConnectionFailure(true)
                .build();
    }
}
