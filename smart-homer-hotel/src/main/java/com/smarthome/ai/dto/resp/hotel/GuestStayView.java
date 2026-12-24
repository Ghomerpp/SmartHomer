package com.smarthome.ai.dto.resp.hotel;

import java.time.LocalDateTime;

public record GuestStayView(
        Long stayId,
        Long guestId,
        String guestName,
        Long roomId,
        String roomNo,
        LocalDateTime checkInAt,
        LocalDateTime checkOutAt,
        String status,
        int nights,
        boolean extractionScheduled,
        LocalDateTime rawRetentionUntil) {
}
