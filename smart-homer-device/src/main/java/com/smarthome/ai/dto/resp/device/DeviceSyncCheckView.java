package com.smarthome.ai.dto.resp.device;

public record DeviceSyncCheckView(
        int dbCount,
        int haCount,
        boolean needsSync,
        String error) {
}
