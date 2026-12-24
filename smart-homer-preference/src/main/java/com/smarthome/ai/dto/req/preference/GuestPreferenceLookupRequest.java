package com.smarthome.ai.dto.req.preference;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record GuestPreferenceLookupRequest(
        @NotBlank(message = "手机号不能为空")
        @Pattern(regexp = "1\\d{10}", message = "手机号为 11 位数字")
        String phone,

        @NotBlank(message = "身份证号不能为空")
        @Pattern(regexp = "(?i)\\d{4}|\\d{17}[\\dX]", message = "身份证号请填写完整号码或后四位")
        String idCard) {
}
