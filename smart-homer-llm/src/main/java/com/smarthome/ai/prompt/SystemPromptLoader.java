package com.smarthome.ai.prompt;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * 启动时加载 SYSTEM_PROMPT.md 并缓存，缺失或为空直接启动失败
 */
@Component
public class SystemPromptLoader {

    private static final Logger log = LoggerFactory.getLogger(SystemPromptLoader.class);
    private static final String PROMPT_LOCATION = "classpath:SYSTEM_PROMPT.md";

    private final String systemPrompt;

    public SystemPromptLoader(ResourceLoader resourceLoader) {
        this.systemPrompt = load(resourceLoader.getResource(PROMPT_LOCATION));
        log.info("System Prompt 加载完成，共 {} 字符", systemPrompt.length());
    }

    public String getSystemPrompt() {
        return systemPrompt;
    }

    private static String load(Resource resource) {
        if (!resource.exists()) {
            throw new IllegalStateException("未找到 SYSTEM_PROMPT.md，请确认它位于项目根目录");
        }
        try (InputStream inputStream = resource.getInputStream()) {
            String content = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8).trim();
            if (content.isEmpty()) {
                throw new IllegalStateException("SYSTEM_PROMPT.md 内容为空");
            }
            return content;
        } catch (IOException e) {
            throw new IllegalStateException("加载 SYSTEM_PROMPT.md 失败", e);
        }
    }
}
