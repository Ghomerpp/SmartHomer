package com.smarthome.ai.dto.resp.preference;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PreferenceView(
        Long id,
        Long stayId,
        String category,
        String content,
        String canonicalKey,
        BigDecimal confidence,
        String sensitivity,
        String sourceType,
        LocalDateTime createdAt) {
}
