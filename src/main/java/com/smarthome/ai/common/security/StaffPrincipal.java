package com.smarthome.ai.common.security;

import com.fasterxml.jackson.annotation.JsonIgnore;

public record StaffPrincipal(
        Long staffId,
        String username,
        String displayName,
        String role,
        Long hotelId) {

    public static final String ROLE_SUPER_ADMIN = "SUPER_ADMIN";
    public static final String ROLE_FRONT_DESK = "FRONT_DESK";

    @JsonIgnore
    public boolean isSuperAdmin() {
        return ROLE_SUPER_ADMIN.equals(role);
    }
}
