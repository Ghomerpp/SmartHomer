package com.smarthome.ai.dto.req.preference;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record CreateCandidateRequest(
        @NotNull(message = "stayId 不能为空")
        Long stayId,

        String category,

        @NotBlank(message = "content 不能为空")
        String content,

        BigDecimal confidence,
        String sensitivity,
        String evidenceJson,
        String sourceType,
        String sourceMessageIds) {
}
