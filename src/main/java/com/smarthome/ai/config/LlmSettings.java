package com.smarthome.ai.config;

/**
 * 当前生效的大模型连接参数快照
 */
public record LlmSettings(String provider, String baseUrl, String apiKey, String model) {
}
