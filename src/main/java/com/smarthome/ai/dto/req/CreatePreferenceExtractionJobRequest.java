package com.smarthome.ai.dto.req;

import jakarta.validation.constraints.NotNull;

public record CreatePreferenceExtractionJobRequest(
        @NotNull(message = "stayId 不能为空")
        Long stayId) {
}
