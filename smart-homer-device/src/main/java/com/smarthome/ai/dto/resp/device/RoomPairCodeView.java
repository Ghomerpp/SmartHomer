package com.smarthome.ai.dto.resp.device;

import java.time.LocalDateTime;

public record RoomPairCodeView(
        Long deviceId,
        String roomNo,
        String deviceNo,
        String code,
        LocalDateTime expiresAt) {
}
