package com.smarthome.ai.service.impl.hotel;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.smarthome.ai.entity.hotel.Guest;
import com.smarthome.ai.entity.hotel.GuestStay;
import com.smarthome.ai.entity.hotel.Room;
import com.smarthome.ai.hotel.api.HotelRoomQueryApi;
import com.smarthome.ai.mapper.hotel.GuestMapper;
import com.smarthome.ai.mapper.hotel.GuestStayMapper;
import com.smarthome.ai.mapper.hotel.RoomMapper;
import org.springframework.stereotype.Component;

@Component
public class HotelRoomQueryApiImpl implements HotelRoomQueryApi {

    private static final String STAY_IN_HOUSE = "IN_HOUSE";

    private final RoomMapper roomMapper;
    private final GuestStayMapper stayMapper;
    private final GuestMapper guestMapper;

    public HotelRoomQueryApiImpl(RoomMapper roomMapper,
                                 GuestStayMapper stayMapper,
                                 GuestMapper guestMapper) {
        this.roomMapper = roomMapper;
        this.stayMapper = stayMapper;
        this.guestMapper = guestMapper;
    }

    @Override
    public RoomInfo findRoom(Long roomId) {
        Room room = roomId == null ? null : roomMapper.selectById(roomId);
        if (room == null) {
            return null;
        }
        return new RoomInfo(room.getId(), room.getRoomNo(), room.getFloor(),
                room.getRoomType(), room.getHotelId());
    }

    @Override
    public StayInfo findActiveStayByRoom(Long roomId) {
        if (roomId == null) {
            return null;
        }
        GuestStay stay = stayMapper.selectOne(new LambdaQueryWrapper<GuestStay>()
                .eq(GuestStay::getRoomId, roomId)
                .eq(GuestStay::getStatus, STAY_IN_HOUSE)
                .orderByDesc(GuestStay::getId)
                .last("LIMIT 1"));
        if (stay == null) {
            return null;
        }
        return new StayInfo(stay.getId(), stay.getRoomId(), stay.getGuestId(), stay.getHotelId());
    }

    @Override
    public GuestInfo findGuest(Long guestId) {
        Guest guest = guestId == null ? null : guestMapper.selectById(guestId);
        if (guest == null) {
            return null;
        }
        return new GuestInfo(guest.getId(), guest.getDisplayName());
    }

    @Override
    public void updateRoomCleaning(Long roomId, int cleaning) {
        if (roomId == null) {
            return;
        }
        roomMapper.update(null, new LambdaUpdateWrapper<Room>()
                .eq(Room::getId, roomId)
                .set(Room::getCleaning, cleaning));
    }
}
