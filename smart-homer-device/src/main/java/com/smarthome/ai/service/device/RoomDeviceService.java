package com.smarthome.ai.service.device;

import com.smarthome.ai.common.security.RoomDevicePrincipal;
import com.smarthome.ai.dto.req.device.CreateRoomDevicesRequest;
import com.smarthome.ai.dto.req.device.PairRoomDeviceRequest;
import com.smarthome.ai.dto.req.device.UpdateRoomDeviceRequest;
import com.smarthome.ai.dto.resp.device.RoomDeviceBatchView;
import com.smarthome.ai.dto.resp.device.RoomDeviceView;
import com.smarthome.ai.dto.resp.device.RoomPairCodeView;
import com.smarthome.ai.dto.resp.device.RoomPairResult;
import com.smarthome.ai.dto.resp.device.RoomStatusView;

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
