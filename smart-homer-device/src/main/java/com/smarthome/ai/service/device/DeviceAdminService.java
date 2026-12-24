package com.smarthome.ai.service.device;

import com.smarthome.ai.dto.resp.device.AdminDeviceView;
import com.smarthome.ai.dto.resp.device.DeviceSyncCheckView;

import java.util.List;

public interface DeviceAdminService {

    List<AdminDeviceView> list();

    DeviceSyncCheckView syncCheck();

    AdminDeviceView bindRoom(Long deviceId, Long roomId);

    String consoleUrl();
}
