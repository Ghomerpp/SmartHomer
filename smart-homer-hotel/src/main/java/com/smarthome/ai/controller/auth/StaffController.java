package com.smarthome.ai.controller.auth;

import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.dto.req.auth.CreateStaffRequest;
import com.smarthome.ai.dto.resp.auth.StaffView;
import com.smarthome.ai.service.auth.StaffAuthService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/staff-members")
public class StaffController {

    private final StaffAuthService staffAuthService;

    public StaffController(StaffAuthService staffAuthService) {
        this.staffAuthService = staffAuthService;
    }

    @PostMapping
    public Result<StaffView> create(@Valid @RequestBody CreateStaffRequest request) {
        return Result.success(staffAuthService.createStaff(request));
    }

    @GetMapping
    public Result<List<StaffView>> list() {
        return Result.success(staffAuthService.listStaff());
    }
}
