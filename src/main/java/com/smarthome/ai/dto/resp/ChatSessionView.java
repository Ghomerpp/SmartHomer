package com.smarthome.ai.dto.resp;

import java.time.LocalDateTime;

public record ChatSessionView(
        String sessionId,
        String title,
        boolean pinned,
        LocalDateTime lastActiveAt,
        LocalDateTime createdAt) {
}
