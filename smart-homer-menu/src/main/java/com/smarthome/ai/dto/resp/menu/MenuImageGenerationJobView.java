package com.smarthome.ai.dto.resp.menu;

import java.time.LocalDateTime;

public record MenuImageGenerationJobView(
        Long id,
        Long menuId,
        Long menuItemId,
        String itemName,
        String status,
        String provider,
        String prompt,
        String imageUrl,
        String errorMessage,
        LocalDateTime createdAt,
        LocalDateTime startedAt,
        LocalDateTime finishedAt) {
}
