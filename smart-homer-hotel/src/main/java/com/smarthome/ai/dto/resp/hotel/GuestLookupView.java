package com.smarthome.ai.dto.resp.hotel;

import java.time.LocalDateTime;

public record GuestLookupView(
        Long guestId,
        String displayName,
        String memberNo,
        String idCardLast4,
        Integer vipLevel,
        Integer pointsBalance,
        Long stayId,
        Long roomId,
        String roomNo,
        LocalDateTime checkInAt,
        LocalDateTime checkOutAt) {
}
