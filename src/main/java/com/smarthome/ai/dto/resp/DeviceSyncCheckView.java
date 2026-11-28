package com.smarthome.ai.dto.resp;

public record DeviceSyncCheckView(
        int dbCount,
        int haCount,
        boolean needsSync,
        String error) {
}
