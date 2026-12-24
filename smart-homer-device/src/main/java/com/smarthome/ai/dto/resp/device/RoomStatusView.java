package com.smarthome.ai.dto.resp.device;

import java.time.LocalDateTime;

public record RoomStatusView(
        boolean active,
        Long roomId,
        String roomNo,
        String deviceNo,
        String guestName,
        Long stayId,
        LocalDateTime serverTime) {
}
