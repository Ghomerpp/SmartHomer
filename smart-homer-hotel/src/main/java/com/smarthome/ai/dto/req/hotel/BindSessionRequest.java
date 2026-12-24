package com.smarthome.ai.dto.req.hotel;

import jakarta.validation.constraints.NotBlank;

public record BindSessionRequest(
        @NotBlank(message = "会话 ID 不能为空")
        String sessionId) {
}
