package com.smarthome.ai.dto.resp.menu;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record MenuCategoryView(
        Long id,
        Long menuId,
        String name,
        Integer status,
        Integer sortOrder,
        Long itemCount,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
