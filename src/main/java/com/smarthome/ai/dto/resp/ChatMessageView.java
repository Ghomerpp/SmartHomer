package com.smarthome.ai.dto.resp;

import java.time.LocalDateTime;

public record ChatMessageView(
        String role,
        String content,
        LocalDateTime createdAt) {
}
