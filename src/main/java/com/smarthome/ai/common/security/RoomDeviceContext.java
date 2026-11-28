package com.smarthome.ai.common.security;

import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;

public final class RoomDeviceContext {

    private static final ThreadLocal<RoomDevicePrincipal> HOLDER = new ThreadLocal<>();

    private RoomDeviceContext() {
    }

    public static void set(RoomDevicePrincipal principal) {
        HOLDER.set(principal);
    }

    public static void clear() {
        HOLDER.remove();
    }

    public static RoomDevicePrincipal require() {
        RoomDevicePrincipal principal = HOLDER.get();
        if (principal == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "房间设备未配对");
        }
        return principal;
    }
}
