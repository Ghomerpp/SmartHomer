package com.smarthome.ai.service;

import com.smarthome.ai.dto.req.CheckInRequest;
import com.smarthome.ai.dto.resp.GuestLookupView;
import com.smarthome.ai.dto.resp.GuestStayView;
import com.smarthome.ai.dto.resp.RoomView;

import java.util.List;

/**
 * 住客识别、入住、退房
 */
public interface GuestService {

    GuestLookupView lookup(Long hotelId, String memberNo, String idCard);

    GuestLookupView lookupByPhone(Long hotelId, String phone);

    GuestStayView checkIn(CheckInRequest request);

    GuestStayView checkout(Long stayId, Long operatorId);

    /**
     * 把一次对话会话绑定到入住记录，供偏好抽取使用。
     */
    void bindSession(Long stayId, String sessionId);

    List<RoomView> listRooms(Long hotelId);
}
