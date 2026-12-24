package com.smarthome.ai.controller.preference;

import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.dto.req.preference.CreateGuestPreferenceRequest;
import com.smarthome.ai.dto.req.preference.UpdateGuestPreferenceRequest;
import com.smarthome.ai.dto.resp.preference.GuestPreferenceProfileView;
import com.smarthome.ai.dto.resp.preference.PreferenceView;
import com.smarthome.ai.service.preference.GuestPreferenceAdminService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminGuestPreferenceController {

    private final GuestPreferenceAdminService preferenceAdminService;

    public AdminGuestPreferenceController(GuestPreferenceAdminService preferenceAdminService) {
        this.preferenceAdminService = preferenceAdminService;
    }

    @GetMapping("/guest-preferences")
    public Result<GuestPreferenceProfileView> lookup(
            @RequestParam("phone") String phone,
            @RequestParam("idCard") String idCard,
            @RequestHeader(value = "X-Secondary-Password", required = false) String secondaryPassword) {
        return Result.success(preferenceAdminService.lookup(phone, idCard, secondaryPassword));
    }

    @PostMapping("/guests/{guestId}/preferences")
    public Result<PreferenceView> create(
            @PathVariable("guestId") Long guestId,
            @RequestHeader(value = "X-Secondary-Password", required = false) String secondaryPassword,
            @Valid @RequestBody CreateGuestPreferenceRequest request) {
        return Result.success(preferenceAdminService.create(guestId, request, secondaryPassword));
    }

    @PatchMapping("/guest-preferences/{preferenceId}")
    public Result<PreferenceView> update(
            @PathVariable("preferenceId") Long preferenceId,
            @RequestHeader(value = "X-Secondary-Password", required = false) String secondaryPassword,
            @Valid @RequestBody UpdateGuestPreferenceRequest request) {
        return Result.success(preferenceAdminService.update(preferenceId, request, secondaryPassword));
    }

    @DeleteMapping("/guest-preferences/{preferenceId}")
    public Result<Void> delete(
            @PathVariable("preferenceId") Long preferenceId,
            @RequestHeader(value = "X-Secondary-Password", required = false) String secondaryPassword) {
        preferenceAdminService.delete(preferenceId, secondaryPassword);
        return Result.success(null);
    }
}
