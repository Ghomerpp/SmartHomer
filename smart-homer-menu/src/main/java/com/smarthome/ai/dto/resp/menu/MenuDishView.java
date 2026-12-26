package com.smarthome.ai.dto.resp.menu;

import java.math.BigDecimal;

public record MenuDishView(
        Long menuId,
        String menuName,
        Integer weekday,
        String weekdayLabel,
        Long categoryId,
        String categoryName,
        String name,
        BigDecimal price,
        String unit,
        String tags,
        String mealPeriods,
        String imageUrl,
        boolean hasImage,
        Integer status,
        String statusLabel) {
}
