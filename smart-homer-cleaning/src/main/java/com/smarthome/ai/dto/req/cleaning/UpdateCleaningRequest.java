package com.smarthome.ai.dto.req.cleaning;

import jakarta.validation.constraints.NotBlank;

public record UpdateCleaningRequest(
        @NotBlank(message = "状态不能为空")
        String status) {
}
