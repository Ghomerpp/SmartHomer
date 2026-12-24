package com.smarthome.ai.common.security;

public record RoomDevicePrincipal(
        Long deviceId,
        Long hotelId,
        Long roomId,
        String deviceNo,
        String roomNo) {
}
