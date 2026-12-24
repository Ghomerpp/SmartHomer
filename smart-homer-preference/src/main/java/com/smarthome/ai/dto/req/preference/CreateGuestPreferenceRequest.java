package com.smarthome.ai.dto.req.preference;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateGuestPreferenceRequest(
        @Size(max = 64, message = "分类过长")
        String category,

        @NotBlank(message = "偏好内容不能为空")
        @Size(max = 512, message = "偏好内容过长")
        String content,

        String sensitivity) {
}
