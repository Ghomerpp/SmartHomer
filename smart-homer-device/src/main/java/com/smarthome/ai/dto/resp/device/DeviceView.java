package com.smarthome.ai.dto.resp.device;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 设备列表视图：数据库元数据 + HA 实时状态
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DeviceView(
        Long id,
        String entityId,
        String friendlyName,
        String domain,
        String room,
        String aliases,
        Integer enabled,
        Integer available,
        boolean synced,
        boolean online,
        String state) {
}
