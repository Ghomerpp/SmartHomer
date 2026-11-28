package com.smarthome.ai.service;

import com.smarthome.ai.dto.resp.AdminDeviceView;
import com.smarthome.ai.dto.resp.DeviceSyncCheckView;

import java.util.List;

public interface DeviceAdminService {

    List<AdminDeviceView> list();

    DeviceSyncCheckView syncCheck();

    AdminDeviceView bindRoom(Long deviceId, Long roomId);

    String consoleUrl();
}
