package com.smarthome.ai.dto.resp.menu;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record MenuView(
        Long id,
        Long hotelId,
        String name,
        String description,
        Integer weekday,
        String menuType,
        Integer status,
        Integer sortOrder,
        Long categoryCount,
        Long itemCount,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
