package com.smarthome.ai.dto.resp.auth;

public record StaffView(
        Long id,
        String username,
        String displayName,
        String role,
        Long hotelId) {
}
