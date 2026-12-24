package com.smarthome.ai.controller.hotel;

import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.common.security.StaffContext;
import com.smarthome.ai.dto.req.hotel.BindSessionRequest;
import com.smarthome.ai.dto.req.hotel.CheckInRequest;
import com.smarthome.ai.dto.req.hotel.UpdateStayRequest;
import com.smarthome.ai.dto.resp.hotel.GuestLookupView;
import com.smarthome.ai.dto.resp.hotel.GuestStayView;
import com.smarthome.ai.dto.resp.hotel.RoomView;
import com.smarthome.ai.service.hotel.GuestService;
import jakarta.validation.Valid;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/api/v1")
public class GuestController {

    private final GuestService guestService;

    public GuestController(GuestService guestService) {
        this.guestService = guestService;
    }

    @GetMapping("/guests")
    public Result<GuestLookupView> lookup(@RequestParam("hotelId") Long hotelId,
                                          @RequestParam(value = "memberNo", required = false) String memberNo,
                                          @RequestParam(value = "idCard", required = false) String idCard,
                                          @RequestParam(value = "phone", required = false) String phone) {
        StaffContext.requireHotelAccess(hotelId);
        if (StringUtils.hasText(phone)) {
            return Result.success(guestService.lookupByPhone(hotelId, phone));
        }
        return Result.success(guestService.lookup(hotelId, memberNo, idCard));
    }

    @GetMapping("/rooms")
    public Result<List<RoomView>> rooms(@RequestParam("hotelId") Long hotelId) {
        return Result.success(guestService.listRooms(hotelId));
    }

    @PostMapping("/stays")
    public Result<GuestStayView> checkIn(@Valid @RequestBody CheckInRequest request) {
        StaffContext.requireHotelAccess(request.hotelId());
        return Result.success(guestService.checkIn(request));
    }

    @PatchMapping("/stays/{stayId}")
    public Result<GuestStayView> updateStay(@PathVariable("stayId") Long stayId,
                                            @Valid @RequestBody UpdateStayRequest request) {
        String status = request.status().trim().toUpperCase(Locale.ROOT);
        if (!"CHECKED_OUT".equals(status)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "住宿状态仅支持更新为 CHECKED_OUT");
        }
        return Result.success(guestService.checkout(stayId, request.operatorId()));
    }

    @PostMapping("/stays/{stayId}/session-bindings")
    public Result<Void> bindSession(@PathVariable("stayId") Long stayId,
                                    @Valid @RequestBody BindSessionRequest request) {
        guestService.bindSession(stayId, request.sessionId());
        return Result.success();
    }
}
