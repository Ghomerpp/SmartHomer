package com.smarthome.ai.dto.resp.hotel;

import java.time.LocalDateTime;

public record RoomView(
        Long id,
        String roomNo,
        String floor,
        String roomType,
        String status,
        boolean available,
        Long activeStayId,
        String guestName,
        LocalDateTime checkInAt,
        LocalDateTime checkOutAt,
        String cleaningSource,
        LocalDateTime cleaningScheduledAt) {
}
