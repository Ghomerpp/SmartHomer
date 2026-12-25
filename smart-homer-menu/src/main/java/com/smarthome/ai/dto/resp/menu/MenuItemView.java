package com.smarthome.ai.dto.resp.menu;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record MenuItemView(
        Long id,
        Long menuId,
        Long categoryId,
        String categoryName,
        String name,
        String description,
        BigDecimal price,
        String unit,
        String imageUrl,
        String tags,
        Integer status,
        Integer sortOrder,
        String mealPeriods,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
