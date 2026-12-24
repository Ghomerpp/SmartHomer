package com.smarthome.ai.controller.device;

import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.dto.req.device.UpdateDeviceRoomRequest;
import com.smarthome.ai.dto.resp.device.AdminDeviceView;
import com.smarthome.ai.dto.resp.device.DeviceSyncCheckView;
import com.smarthome.ai.service.device.DeviceAdminService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminDeviceController {

    private final DeviceAdminService deviceAdminService;

    public AdminDeviceController(DeviceAdminService deviceAdminService) {
        this.deviceAdminService = deviceAdminService;
    }

    @GetMapping("/devices")
    public Result<List<AdminDeviceView>> list() {
        return Result.success(deviceAdminService.list());
    }

    @PatchMapping("/devices/{id}")
    public Result<AdminDeviceView> bindRoom(@PathVariable("id") Long id,
                                            @RequestBody UpdateDeviceRoomRequest request) {
        return Result.success(deviceAdminService.bindRoom(id, request.roomId()));
    }

    @GetMapping("/devices/sync-status")
    public Result<DeviceSyncCheckView> syncCheck() {
        return Result.success(deviceAdminService.syncCheck());
    }

    @GetMapping("/home-assistant-url")
    public Result<String> haUrl() {
        return Result.success(deviceAdminService.consoleUrl());
    }
}
