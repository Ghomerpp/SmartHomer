package com.smarthome.ai.dto.resp;

import java.time.LocalDateTime;

public record LoginResponse(
        String token,
        LocalDateTime expiresAt,
        StaffView staff) {
}
