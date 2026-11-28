package com.smarthome.ai.common.security;

import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;

public final class StaffContext {

    private static final ThreadLocal<StaffPrincipal> HOLDER = new ThreadLocal<>();

    private StaffContext() {
    }

    public static void set(StaffPrincipal principal) {
        HOLDER.set(principal);
    }

    public static void clear() {
        HOLDER.remove();
    }

    public static StaffPrincipal current() {
        return HOLDER.get();
    }

    public static StaffPrincipal requireStaff() {
        StaffPrincipal principal = HOLDER.get();
        if (principal == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "请先登录");
        }
        return principal;
    }

    public static StaffPrincipal requireSuperAdmin() {
        StaffPrincipal principal = requireStaff();
        if (!principal.isSuperAdmin()) {
            throw new BusinessException(ResultCode.FORBIDDEN, "仅超级管理员可操作");
        }
        return principal;
    }

    public static StaffPrincipal requireHotelAccess(Long hotelId) {
        StaffPrincipal principal = requireStaff();
        if (principal.isSuperAdmin()) {
            return principal;
        }
        if (hotelId == null || !hotelId.equals(principal.hotelId())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权访问该酒店数据");
        }
        return principal;
    }
}
