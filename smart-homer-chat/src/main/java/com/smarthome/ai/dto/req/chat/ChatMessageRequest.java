package com.smarthome.ai.dto.req.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChatMessageRequest(
        @NotBlank(message = "消息内容不能为空")
        @Size(max = 4000, message = "消息内容过长")
        String message,

        String sessionId) {
}
