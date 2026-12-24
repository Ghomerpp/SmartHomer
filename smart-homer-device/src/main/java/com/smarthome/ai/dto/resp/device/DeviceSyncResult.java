package com.smarthome.ai.dto.resp.device;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 设备同步结果摘要
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DeviceSyncResult(
        int added,
        int updated,
        int unavailable,
        int total,
        long durationMs,
        boolean skipped,
        String error) {

    public static DeviceSyncResult alreadyRunning() {
        return new DeviceSyncResult(0, 0, 0, 0, 0, true, null);
    }

    public static DeviceSyncResult failed(String error) {
        return new DeviceSyncResult(0, 0, 0, 0, 0, false, error);
    }
}
