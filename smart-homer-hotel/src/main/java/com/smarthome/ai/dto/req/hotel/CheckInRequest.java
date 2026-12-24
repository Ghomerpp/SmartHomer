package com.smarthome.ai.dto.req.hotel;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.LocalDateTime;

public record CheckInRequest(
        @NotNull(message = "hotelId 不能为空")
        Long hotelId,

        @NotNull(message = "roomId 不能为空")
        Long roomId,

        @NotBlank(message = "手机号不能为空")
        @Pattern(regexp = "1\\d{10}", message = "手机号为 11 位数字")
        String phone,

        @Pattern(regexp = "\\d{17}[\\dXx]?", message = "身份证号至少 17 位")
        String idCard,

        String memberNo,
        String displayName,
        String reservationId,
        LocalDateTime checkInAt,
        LocalDateTime checkOutAt,
        Long operatorId,
        Boolean preferenceConsent) {
}
