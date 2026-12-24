package com.smarthome.ai.dto.resp.device;

public record RoomPairResult(
        String deviceToken,
        Long deviceId,
        String deviceNo,
        Long roomId,
        String roomNo) {
}
