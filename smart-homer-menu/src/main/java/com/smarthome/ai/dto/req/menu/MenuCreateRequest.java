package com.smarthome.ai.dto.req.menu;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record MenuCreateRequest(
        @NotNull(message = "hotelId 不能为空")
        Long hotelId,

        @NotBlank(message = "菜单名称不能为空")
        @Size(max = 128, message = "菜单名称不能超过128个字符")
        String name,

        @Size(max = 512, message = "菜单说明不能超过512个字符")
        String description,

        @Min(value = 1, message = "星期必须在1-7之间")
        @Max(value = 7, message = "星期必须在1-7之间")
        Integer weekday,

        @Size(max = 32, message = "菜单类型不能超过32个字符")
        String menuType,

        @Min(value = 0, message = "状态不合法")
        @Max(value = 1, message = "状态不合法")
        Integer status,

        Integer sortOrder) {
}
