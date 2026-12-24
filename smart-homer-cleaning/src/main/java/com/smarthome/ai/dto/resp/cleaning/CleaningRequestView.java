package com.smarthome.ai.dto.resp.cleaning;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CleaningRequestView(
        Long id,
        Long roomId,
        String roomNo,
        String floor,
        String roomType,
        Long stayId,
        Long guestId,
        String guestName,
        String source,
        String status,
        String note,
        LocalDateTime requestedAt,
        LocalDateTime scheduledAt,
        LocalDateTime completedAt) {
}
