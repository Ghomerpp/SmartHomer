package com.smarthome.ai.common.security;

import com.smarthome.ai.common.exception.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StaffContextTest {

    @AfterEach
    void tearDown() {
        StaffContext.clear();
    }

    @Test
    void shouldRequireLogin() {
        assertThatThrownBy(StaffContext::requireStaff)
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("请先登录");
    }

    @Test
    void frontDeskShouldOnlyAccessOwnHotel() {
        StaffContext.set(new StaffPrincipal(1L, "front", "前台",
                StaffPrincipal.ROLE_FRONT_DESK, 1L));

        assertThat(StaffContext.requireHotelAccess(1L)).isNotNull();
        assertThatThrownBy(() -> StaffContext.requireHotelAccess(2L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("无权访问");
    }

    @Test
    void superAdminShouldAccessAnyHotel() {
        StaffContext.set(new StaffPrincipal(2L, "admin", "超管",
                StaffPrincipal.ROLE_SUPER_ADMIN, null));

        assertThat(StaffContext.requireHotelAccess(99L)).isNotNull();
    }
}
