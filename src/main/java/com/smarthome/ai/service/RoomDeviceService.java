package com.smarthome.ai.service;

import com.smarthome.ai.common.security.RoomDevicePrincipal;
import com.smarthome.ai.dto.req.CreateRoomDevicesRequest;
import com.smarthome.ai.dto.req.PairRoomDeviceRequest;
import com.smarthome.ai.dto.req.UpdateRoomDeviceRequest;
import com.smarthome.ai.dto.resp.RoomDeviceBatchView;
import com.smarthome.ai.dto.resp.RoomDeviceView;
import com.smarthome.ai.dto.resp.RoomPairCodeView;
import com.smarthome.ai.dto.resp.RoomPairResult;
import com.smarthome.ai.dto.resp.RoomStatusView;

import java.util.List;

public interface RoomDeviceService {

    RoomDeviceBatchView batchCreate(CreateRoomDevicesRequest request);

    List<RoomDeviceView> list(Long hotelId, String floor, Integer status, String keyword);

    RoomPairCodeView generatePairCode(Long deviceId);

    RoomDeviceView update(Long deviceId, UpdateRoomDeviceRequest request);

    void revoke(Long deviceId);

    RoomPairResult pair(PairRoomDeviceRequest request, String clientIp);

    RoomStatusView status();

    RoomDevicePrincipal authenticate(String token);
}
