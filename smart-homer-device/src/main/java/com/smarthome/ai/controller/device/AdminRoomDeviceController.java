package com.smarthome.ai.controller.device;

import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.dto.req.device.CreateRoomDevicesRequest;
import com.smarthome.ai.dto.req.device.UpdateRoomDeviceRequest;
import com.smarthome.ai.dto.resp.device.RoomDeviceBatchView;
import com.smarthome.ai.dto.resp.device.RoomDeviceView;
import com.smarthome.ai.dto.resp.device.RoomPairCodeView;
import com.smarthome.ai.service.device.RoomDeviceService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/room-devices")
public class AdminRoomDeviceController {

    private final RoomDeviceService roomDeviceService;

    public AdminRoomDeviceController(RoomDeviceService roomDeviceService) {
        this.roomDeviceService = roomDeviceService;
    }

    @PostMapping
    public Result<RoomDeviceBatchView> batchCreate(@Valid @RequestBody CreateRoomDevicesRequest request) {
        return Result.success(roomDeviceService.batchCreate(request));
    }

    @GetMapping
    public Result<List<RoomDeviceView>> list(
            @RequestParam(value = "hotelId", required = false) Long hotelId,
            @RequestParam(value = "floor", required = false) String floor,
            @RequestParam(value = "status", required = false) Integer status,
            @RequestParam(value = "keyword", required = false) String keyword) {
        return Result.success(roomDeviceService.list(hotelId, floor, status, keyword));
    }

    @PostMapping("/{id}/pair-codes")
    public Result<RoomPairCodeView> generatePairCode(@PathVariable("id") Long id) {
        return Result.success(roomDeviceService.generatePairCode(id));
    }

    @DeleteMapping("/{id}/pairing")
    public Result<Void> revoke(@PathVariable("id") Long id) {
        roomDeviceService.revoke(id);
        return Result.success(null);
    }

    @PatchMapping("/{id}")
    public Result<RoomDeviceView> update(@PathVariable("id") Long id,
                                         @Valid @RequestBody UpdateRoomDeviceRequest request) {
        return Result.success(roomDeviceService.update(id, request));
    }
}
