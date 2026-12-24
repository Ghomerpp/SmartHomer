package com.smarthome.ai.dto.req.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateStaffRequest(
        @NotBlank(message = "用户名不能为空")
        String username,

        @NotBlank(message = "密码不能为空")
        @Size(min = 6, message = "密码至少 6 位")
        String password,

        @NotBlank(message = "显示名不能为空")
        String displayName,

        @NotBlank(message = "角色不能为空")
        String role,

        Long hotelId) {
}
