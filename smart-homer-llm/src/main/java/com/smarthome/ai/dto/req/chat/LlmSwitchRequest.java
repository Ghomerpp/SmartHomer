package com.smarthome.ai.dto.req.chat;

import jakarta.validation.constraints.NotBlank;

public record LlmSwitchRequest(
        @NotBlank(message = "provider 不能为空")
        String provider,

        String model) {
}
