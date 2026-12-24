package com.smarthome.ai.dto.req.preference;

import jakarta.validation.constraints.NotBlank;

public record ReviewCandidateRequest(
        @NotBlank(message = "action 不能为空")
        String action,

        String content,
        String category,
        String sensitivity,
        String note,
        Long mergeIntoPreferenceId) {
}
