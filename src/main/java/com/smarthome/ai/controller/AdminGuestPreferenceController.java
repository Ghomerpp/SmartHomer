package com.smarthome.ai.controller;

import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.dto.req.CreateGuestPreferenceRequest;
import com.smarthome.ai.dto.req.GuestPreferenceLookupRequest;
import com.smarthome.ai.dto.req.UpdateGuestPreferenceRequest;
import com.smarthome.ai.dto.resp.GuestPreferenceProfileView;
import com.smarthome.ai.dto.resp.PreferenceView;
import com.smarthome.ai.service.GuestPreferenceAdminService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/guest-preferences")
public class AdminGuestPreferenceController {

    private final GuestPreferenceAdminService preferenceAdminService;

    public AdminGuestPreferenceController(GuestPreferenceAdminService preferenceAdminService) {
        this.preferenceAdminService = preferenceAdminService;
    }

    @PostMapping("/lookup")
    public Result<GuestPreferenceProfileView> lookup(
            @RequestHeader(value = "X-Secondary-Password", required = false) String secondaryPassword,
            @Valid @RequestBody GuestPreferenceLookupRequest request) {
        return Result.success(preferenceAdminService.lookup(
                request.phone(), request.idCard(), secondaryPassword));
    }

    @PostMapping("/guests/{guestId}")
    public Result<PreferenceView> create(
            @PathVariable("guestId") Long guestId,
            @RequestHeader(value = "X-Secondary-Password", required = false) String secondaryPassword,
            @Valid @RequestBody CreateGuestPreferenceRequest request) {
        return Result.success(preferenceAdminService.create(guestId, request, secondaryPassword));
    }

    @PatchMapping("/{preferenceId}")
    public Result<PreferenceView> update(
            @PathVariable("preferenceId") Long preferenceId,
            @RequestHeader(value = "X-Secondary-Password", required = false) String secondaryPassword,
            @Valid @RequestBody UpdateGuestPreferenceRequest request) {
        return Result.success(preferenceAdminService.update(preferenceId, request, secondaryPassword));
    }

    @DeleteMapping("/{preferenceId}")
    public Result<Void> delete(
            @PathVariable("preferenceId") Long preferenceId,
            @RequestHeader(value = "X-Secondary-Password", required = false) String secondaryPassword) {
        preferenceAdminService.delete(preferenceId, secondaryPassword);
        return Result.success(null);
    }
}
