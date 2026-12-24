package com.smarthome.ai.hotel.api;

/**
 * 酒店域对外只读查询与房间清洁状态更新接口。
 */
public interface HotelRoomQueryApi {

    RoomInfo findRoom(Long roomId);

    StayInfo findActiveStayByRoom(Long roomId);

    GuestInfo findGuest(Long guestId);

    void updateRoomCleaning(Long roomId, int cleaning);

    record RoomInfo(Long id, String roomNo, String floor, String roomType, Long hotelId) {
    }

    record StayInfo(Long id, Long roomId, Long guestId, Long hotelId) {
    }

    record GuestInfo(Long id, String displayName) {
    }
}
