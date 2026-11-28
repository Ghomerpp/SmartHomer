package com.smarthome.ai.controller;

import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.common.security.StaffContext;
import com.smarthome.ai.dto.req.CheckInRequest;
import com.smarthome.ai.dto.resp.GuestLookupView;
import com.smarthome.ai.dto.resp.GuestStayView;
import com.smarthome.ai.dto.resp.RoomView;
import com.smarthome.ai.service.GuestService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/guests")
public class GuestController {

    private final GuestService guestService;

    public GuestController(GuestService guestService) {
        this.guestService = guestService;
    }

    @GetMapping("/lookup")
    public Result<GuestLookupView> lookup(@RequestParam("hotelId") Long hotelId,
                                          @RequestParam(value = "memberNo", required = false) String memberNo,
                                          @RequestParam(value = "idCard", required = false) String idCard) {
        StaffContext.requireHotelAccess(hotelId);
        return Result.success(guestService.lookup(hotelId, memberNo, idCard));
    }

    @GetMapping("/lookup-by-phone")
    public Result<GuestLookupView> lookupByPhone(@RequestParam("hotelId") Long hotelId,
                                                 @RequestParam("phone") String phone) {
        StaffContext.requireHotelAccess(hotelId);
        return Result.success(guestService.lookupByPhone(hotelId, phone));
    }

    @GetMapping("/rooms")
    public Result<List<RoomView>> rooms(@RequestParam("hotelId") Long hotelId) {
        return Result.success(guestService.listRooms(hotelId));
    }

    @PostMapping("/check-in")
    public Result<GuestStayView> checkIn(@Valid @RequestBody CheckInRequest request) {
        StaffContext.requireHotelAccess(request.hotelId());
        return Result.success(guestService.checkIn(request));
    }

    @PostMapping("/stays/{stayId}/checkout")
    public Result<GuestStayView> checkout(@PathVariable("stayId") Long stayId,
                                          @RequestParam(value = "operatorId", required = false) Long operatorId) {
        return Result.success(guestService.checkout(stayId, operatorId));
    }

    @PostMapping("/stays/{stayId}/sessions/{sessionId}/bind")
    public Result<Void> bindSession(@PathVariable("stayId") Long stayId,
                                    @PathVariable("sessionId") String sessionId) {
        guestService.bindSession(stayId, sessionId);
        return Result.success();
    }
}
