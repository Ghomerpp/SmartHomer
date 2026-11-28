package com.smarthome.ai.controller;

import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.dto.req.LoginRequest;
import com.smarthome.ai.dto.resp.LoginResponse;
import com.smarthome.ai.dto.resp.StaffView;
import com.smarthome.ai.service.StaffAuthService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final StaffAuthService staffAuthService;

    public AuthController(StaffAuthService staffAuthService) {
        this.staffAuthService = staffAuthService;
    }

    @PostMapping("/login")
    public Result<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return Result.success(staffAuthService.login(request));
    }

    @GetMapping("/me")
    public Result<StaffView> me() {
        return Result.success(staffAuthService.me());
    }

    @PostMapping("/logout")
    public Result<Void> logout(@RequestHeader(value = "Authorization", required = false) String authorization) {
        String token = authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7).trim() : null;
        staffAuthService.logout(token);
        return Result.success(null);
    }
}
