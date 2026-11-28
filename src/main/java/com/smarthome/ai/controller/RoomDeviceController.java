package com.smarthome.ai.controller;

import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.dto.req.PairRoomDeviceRequest;
import com.smarthome.ai.dto.resp.RoomPairResult;
import com.smarthome.ai.dto.resp.RoomStatusView;
import com.smarthome.ai.service.RoomDeviceService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/room")
public class RoomDeviceController {

    private final RoomDeviceService roomDeviceService;

    public RoomDeviceController(RoomDeviceService roomDeviceService) {
        this.roomDeviceService = roomDeviceService;
    }

    @PostMapping("/pair")
    public Result<RoomPairResult> pair(@Valid @RequestBody PairRoomDeviceRequest request,
                                       HttpServletRequest httpRequest) {
        return Result.success(roomDeviceService.pair(request, httpRequest.getRemoteAddr()));
    }

    @GetMapping("/status")
    public Result<RoomStatusView> status() {
        return Result.success(roomDeviceService.status());
    }
}
