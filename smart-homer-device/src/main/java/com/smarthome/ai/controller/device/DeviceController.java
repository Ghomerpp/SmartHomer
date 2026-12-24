package com.smarthome.ai.controller.device;

import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.dto.resp.device.DeviceSyncResult;
import com.smarthome.ai.dto.resp.device.DeviceView;
import com.smarthome.ai.service.device.DeviceService;
import com.smarthome.ai.service.device.DeviceSyncService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class DeviceController {

    private final DeviceSyncService deviceSyncService;
    private final DeviceService deviceService;

    public DeviceController(DeviceSyncService deviceSyncService, DeviceService deviceService) {
        this.deviceSyncService = deviceSyncService;
        this.deviceService = deviceService;
    }

    @GetMapping("/devices")
    public Result<List<DeviceView>> list() {
        return Result.success(deviceService.listDevices());
    }

    @PostMapping("/device-sync-jobs")
    public Result<DeviceSyncResult> sync() {
        DeviceSyncResult result = deviceSyncService.sync();
        if (result.error() != null) {
            return Result.failed(ResultCode.SERVICE_UNAVAILABLE, result.error());
        }
        return Result.success(result);
    }
}
