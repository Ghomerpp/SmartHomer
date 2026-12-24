package com.smarthome.ai.dto.resp.preference;

import java.util.List;

public record GuestPreferenceProfileView(
        Long guestId,
        String displayName,
        String memberNo,
        String idCardLast4,
        List<PreferenceView> preferences) {
}
