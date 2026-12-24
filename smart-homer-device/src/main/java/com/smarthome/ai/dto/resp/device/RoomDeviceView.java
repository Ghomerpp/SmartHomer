package com.smarthome.ai.dto.resp.device;

import java.time.LocalDateTime;

public record RoomDeviceView(
        Long id,
        Long hotelId,
        Long roomId,
        String roomNo,
        String floor,
        String deviceNo,
        String deviceType,
        String name,
        Integer status,
        String statusLabel,
        boolean online,
        LocalDateTime lastSeenAt,
        String firmwareVersion,
        LocalDateTime pairedAt,
        LocalDateTime pairCodeExpiresAt) {
}
