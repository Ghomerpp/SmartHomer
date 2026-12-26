package com.smarthome.ai.common.security;

/**
 * 房间对话期间的设备作用域：设置后，设备清单与设备解析只允许访问该房间的设备。
 */
public final class DeviceScopeContext {

    private static final ThreadLocal<Long> ROOM_HOLDER = new ThreadLocal<>();
    private static final ThreadLocal<Long> HOTEL_HOLDER = new ThreadLocal<>();

    private DeviceScopeContext() {
    }

    public static void set(Long roomId) {
        ROOM_HOLDER.set(roomId);
    }

    public static void set(Long roomId, Long hotelId) {
        ROOM_HOLDER.set(roomId);
        HOTEL_HOLDER.set(hotelId);
    }

    public static void clear() {
        ROOM_HOLDER.remove();
        HOTEL_HOLDER.remove();
    }

    public static Long currentRoomId() {
        return ROOM_HOLDER.get();
    }

    public static Long currentHotelId() {
        return HOTEL_HOLDER.get();
    }
}
