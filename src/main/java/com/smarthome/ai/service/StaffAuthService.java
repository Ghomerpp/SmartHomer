package com.smarthome.ai.service;

import com.smarthome.ai.dto.req.CreateStaffRequest;
import com.smarthome.ai.dto.req.LoginRequest;
import com.smarthome.ai.dto.resp.LoginResponse;
import com.smarthome.ai.dto.resp.StaffView;

import java.util.List;

public interface StaffAuthService {

    LoginResponse login(LoginRequest request);

    void logout(String token);

    StaffView me();

    StaffView createStaff(CreateStaffRequest request);

    List<StaffView> listStaff();
}
