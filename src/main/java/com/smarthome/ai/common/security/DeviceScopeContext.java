package com.smarthome.ai.common.security;

/**
 * 房间对话期间的设备作用域：设置后，设备清单与设备解析只允许访问该房间的设备。
 */
public final class DeviceScopeContext {

    private static final ThreadLocal<Long> HOLDER = new ThreadLocal<>();

    private DeviceScopeContext() {
    }

    public static void set(Long roomId) {
        HOLDER.set(roomId);
    }

    public static void clear() {
        HOLDER.remove();
    }

    public static Long currentRoomId() {
        return HOLDER.get();
    }
}
