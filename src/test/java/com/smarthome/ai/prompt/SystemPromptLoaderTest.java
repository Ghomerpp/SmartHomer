package com.smarthome.ai.prompt;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import static org.assertj.core.api.Assertions.assertThat;

class SystemPromptLoaderTest {

    @Test
    void shouldLoadSystemPromptFromClasspath() {
        SystemPromptLoader loader = new SystemPromptLoader(new DefaultResourceLoader());

        assertThat(loader.getSystemPrompt()).isNotBlank();
        assertThat(loader.getSystemPrompt()).contains("全屋智能助手");
    }
}
