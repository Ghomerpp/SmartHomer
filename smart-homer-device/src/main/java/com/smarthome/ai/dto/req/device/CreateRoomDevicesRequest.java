package com.smarthome.ai.dto.req.device;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateRoomDevicesRequest(
        Long hotelId,

        @NotNull(message = "起始楼层不能为空")
        @Min(value = 1, message = "起始楼层不合法")
        @Max(value = 99, message = "起始楼层不合法")
        Integer floorFrom,

        @NotNull(message = "结束楼层不能为空")
        @Min(value = 1, message = "结束楼层不合法")
        @Max(value = 99, message = "结束楼层不合法")
        Integer floorTo,

        String deviceType,

        @NotBlank(message = "设备编号后缀不能为空")
        @Size(max = 16, message = "设备编号后缀过长")
        String suffix) {
}
