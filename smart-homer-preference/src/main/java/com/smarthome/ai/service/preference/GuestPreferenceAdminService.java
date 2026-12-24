package com.smarthome.ai.service.preference;

import com.smarthome.ai.dto.req.preference.CreateGuestPreferenceRequest;
import com.smarthome.ai.dto.req.preference.UpdateGuestPreferenceRequest;
import com.smarthome.ai.dto.resp.preference.GuestPreferenceProfileView;
import com.smarthome.ai.dto.resp.preference.PreferenceView;

public interface GuestPreferenceAdminService {

    GuestPreferenceProfileView lookup(String phone, String idCard, String secondaryPassword);

    PreferenceView create(Long guestId, CreateGuestPreferenceRequest request, String secondaryPassword);

    PreferenceView update(Long preferenceId, UpdateGuestPreferenceRequest request, String secondaryPassword);

    void delete(Long preferenceId, String secondaryPassword);
}
