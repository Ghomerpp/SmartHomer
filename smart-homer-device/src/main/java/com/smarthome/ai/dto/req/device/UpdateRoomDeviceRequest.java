package com.smarthome.ai.dto.req.device;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record UpdateRoomDeviceRequest(
        @Size(max = 64, message = "显示名过长")
        String name,

        @Min(value = 1, message = "状态不合法")
        @Max(value = 2, message = "状态不合法")
        Integer status) {
}
