package com.smarthome.ai.dto.req.menu;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record MenuCategoryUpdateRequest(
        @Size(max = 64, message = "分类名称不能超过64个字符")
        String name,

        @Min(value = 0, message = "状态不合法")
        @Max(value = 1, message = "状态不合法")
        Integer status,

        Integer sortOrder) {
}
