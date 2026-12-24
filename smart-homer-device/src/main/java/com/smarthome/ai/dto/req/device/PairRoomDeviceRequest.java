package com.smarthome.ai.dto.req.device;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record PairRoomDeviceRequest(
        @NotBlank(message = "配对码不能为空")
        @Pattern(regexp = "\\d{6}", message = "配对码为 6 位数字")
        String code,

        @Size(max = 120, message = "设备信息过长")
        String deviceInfo) {
}
