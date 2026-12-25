package com.smarthome.ai.dto.req.menu;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record MenuItemCreateRequest(
        @NotNull(message = "menuId 不能为空")
        Long menuId,

        Long categoryId,

        @Size(max = 64, message = "分类名称不能超过64个字符")
        String categoryName,

        @NotBlank(message = "菜品名称不能为空")
        @Size(max = 128, message = "菜品名称不能超过128个字符")
        String name,

        @Size(max = 512, message = "菜品描述不能超过512个字符")
        String description,

        @DecimalMin(value = "0", message = "价格不能小于0")
        BigDecimal price,

        @Size(max = 16, message = "单位不能超过16个字符")
        String unit,

        @Size(max = 512, message = "图片地址不能超过512个字符")
        String imageUrl,

        @Size(max = 255, message = "标签不能超过255个字符")
        String tags,

        @Min(value = 0, message = "状态不合法")
        @Max(value = 2, message = "状态不合法")
        Integer status,

        Integer sortOrder,

        @Size(max = 128, message = "餐段不能超过128个字符")
        String mealPeriods) {
}
