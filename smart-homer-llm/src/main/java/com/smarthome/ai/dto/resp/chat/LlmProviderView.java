package com.smarthome.ai.dto.resp.chat;

/**
 * 对外展示的 provider 信息，不包含 API Key
 */
public record LlmProviderView(
        String name,
        String baseUrl,
        String defaultModel,
        boolean apiKeyConfigured,
        boolean available) {
}
