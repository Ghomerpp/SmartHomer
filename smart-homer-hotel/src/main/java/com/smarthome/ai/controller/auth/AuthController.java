package com.smarthome.ai.controller.auth;

import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.dto.req.auth.LoginRequest;
import com.smarthome.ai.dto.resp.auth.LoginResponse;
import com.smarthome.ai.dto.resp.auth.StaffView;
import com.smarthome.ai.service.auth.StaffAuthService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth/sessions")
public class AuthController {

    private final StaffAuthService staffAuthService;

    public AuthController(StaffAuthService staffAuthService) {
        this.staffAuthService = staffAuthService;
    }

    @PostMapping
    public Result<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return Result.success(staffAuthService.login(request));
    }

    @GetMapping("/current")
    public Result<StaffView> me() {
        return Result.success(staffAuthService.me());
    }

    @DeleteMapping("/current")
    public Result<Void> logout(@RequestHeader(value = "Authorization", required = false) String authorization) {
        String token = authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7).trim() : null;
        staffAuthService.logout(token);
        return Result.success(null);
    }
}
