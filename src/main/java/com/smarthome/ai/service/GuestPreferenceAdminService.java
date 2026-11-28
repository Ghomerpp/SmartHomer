package com.smarthome.ai.service;

import com.smarthome.ai.dto.req.CreateGuestPreferenceRequest;
import com.smarthome.ai.dto.req.UpdateGuestPreferenceRequest;
import com.smarthome.ai.dto.resp.GuestPreferenceProfileView;
import com.smarthome.ai.dto.resp.PreferenceView;

public interface GuestPreferenceAdminService {

    GuestPreferenceProfileView lookup(String phone, String idCard, String secondaryPassword);

    PreferenceView create(Long guestId, CreateGuestPreferenceRequest request, String secondaryPassword);

    PreferenceView update(Long preferenceId, UpdateGuestPreferenceRequest request, String secondaryPassword);

    void delete(Long preferenceId, String secondaryPassword);
}
