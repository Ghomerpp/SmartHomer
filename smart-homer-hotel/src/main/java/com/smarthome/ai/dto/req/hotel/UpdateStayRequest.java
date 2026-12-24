package com.smarthome.ai.dto.req.hotel;

import jakarta.validation.constraints.NotBlank;

public record UpdateStayRequest(
        @NotBlank(message = "状态不能为空")
        String status,

        Long operatorId) {
}
