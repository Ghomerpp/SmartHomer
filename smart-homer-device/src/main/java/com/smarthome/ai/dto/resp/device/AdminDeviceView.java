package com.smarthome.ai.dto.resp.device;

import java.time.LocalDateTime;

public record AdminDeviceView(
        Long id,
        Long roomId,
        String roomNo,
        String floor,
        String entityId,
        String friendlyName,
        String domain,
        String room,
        String aliases,
        Integer enabled,
        Integer available,
        boolean online,
        String state,
        boolean synced,
        LocalDateTime createdAt) {
}
