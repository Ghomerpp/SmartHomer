package com.smarthome.ai.service.auth;

import com.smarthome.ai.dto.req.auth.CreateStaffRequest;
import com.smarthome.ai.dto.req.auth.LoginRequest;
import com.smarthome.ai.dto.resp.auth.LoginResponse;
import com.smarthome.ai.dto.resp.auth.StaffView;

import java.util.List;

public interface StaffAuthService {

    LoginResponse login(LoginRequest request);

    void logout(String token);

    StaffView me();

    StaffView createStaff(CreateStaffRequest request);

    List<StaffView> listStaff();
}
