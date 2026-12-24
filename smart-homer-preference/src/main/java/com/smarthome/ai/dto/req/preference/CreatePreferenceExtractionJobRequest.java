package com.smarthome.ai.dto.req.preference;

import jakarta.validation.constraints.NotNull;

public record CreatePreferenceExtractionJobRequest(
        @NotNull(message = "stayId 不能为空")
        Long stayId) {
}
