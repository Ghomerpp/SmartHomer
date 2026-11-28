package com.smarthome.ai.dto.resp;

public record RoomPairResult(
        String deviceToken,
        Long deviceId,
        String deviceNo,
        Long roomId,
        String roomNo) {
}
