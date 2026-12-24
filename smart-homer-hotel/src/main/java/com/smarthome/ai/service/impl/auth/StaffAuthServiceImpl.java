package com.smarthome.ai.service.impl.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.common.security.PasswordHasher;
import com.smarthome.ai.common.security.StaffContext;
import com.smarthome.ai.common.security.StaffPrincipal;
import com.smarthome.ai.service.auth.StaffTokenService;
import com.smarthome.ai.dto.req.auth.CreateStaffRequest;
import com.smarthome.ai.dto.req.auth.LoginRequest;
import com.smarthome.ai.dto.resp.auth.LoginResponse;
import com.smarthome.ai.dto.resp.auth.StaffView;
import com.smarthome.ai.entity.hotel.Hotel;
import com.smarthome.ai.entity.auth.StaffUser;
import com.smarthome.ai.mapper.hotel.HotelMapper;
import com.smarthome.ai.mapper.auth.StaffUserMapper;
import com.smarthome.ai.service.auth.StaffAuthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class StaffAuthServiceImpl implements StaffAuthService {

    private static final Logger log = LoggerFactory.getLogger(StaffAuthServiceImpl.class);

    private final StaffUserMapper staffUserMapper;
    private final HotelMapper hotelMapper;
    private final StaffTokenService tokenService;

    public StaffAuthServiceImpl(StaffUserMapper staffUserMapper,
                                HotelMapper hotelMapper,
                                StaffTokenService tokenService) {
        this.staffUserMapper = staffUserMapper;
        this.hotelMapper = hotelMapper;
        this.tokenService = tokenService;
    }

    @Override
    public LoginResponse login(LoginRequest request) {
        if (request == null || !StringUtils.hasText(request.username())
                || !StringUtils.hasText(request.password())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "用户名和密码不能为空");
        }

        StaffUser user = staffUserMapper.selectOne(new LambdaQueryWrapper<StaffUser>()
                .eq(StaffUser::getUsername, request.username().trim()));
        if (user == null || user.getStatus() == null || user.getStatus() != 1
                || !PasswordHasher.matches(request.password(), user.getPasswordHash())) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "用户名或密码错误");
        }

        staffUserMapper.update(null, new LambdaUpdateWrapper<StaffUser>()
                .eq(StaffUser::getId, user.getId())
                .set(StaffUser::getLastLoginAt, LocalDateTime.now()));

        StaffTokenService.TokenResult token = tokenService.issue(user);
        log.info("员工登录: staffId={}, username={}, role={}", user.getId(), user.getUsername(), user.getRole());
        return new LoginResponse(token.token(), token.expiresAt(), toView(user));
    }

    @Override
    public void logout(String token) {
        tokenService.revoke(token);
        log.info("员工注销登录");
    }

    @Override
    public StaffView me() {
        StaffPrincipal principal = StaffContext.requireStaff();
        StaffUser user = staffUserMapper.selectById(principal.staffId());
        if (user == null || user.getStatus() == null || user.getStatus() != 1) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "账号不存在或已停用");
        }
        return toView(user);
    }

    @Override
    public StaffView createStaff(CreateStaffRequest request) {
        StaffContext.requireSuperAdmin();

        String username = request.username() == null ? "" : request.username().trim();
        String role = request.role() == null ? "" : request.role().trim().toUpperCase();
        if (!StaffPrincipal.ROLE_SUPER_ADMIN.equals(role)
                && !StaffPrincipal.ROLE_FRONT_DESK.equals(role)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "角色只能是 SUPER_ADMIN 或 FRONT_DESK");
        }
        if (StaffPrincipal.ROLE_FRONT_DESK.equals(role)) {
            if (request.hotelId() == null) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "前台管理员必须指定酒店");
            }
            Hotel hotel = hotelMapper.selectById(request.hotelId());
            if (hotel == null || hotel.getStatus() == null || hotel.getStatus() != 1) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "酒店不存在或已停用");
            }
        }

        Long exists = staffUserMapper.selectCount(new LambdaQueryWrapper<StaffUser>()
                .eq(StaffUser::getUsername, username));
        if (exists != null && exists > 0) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "用户名已存在");
        }

        StaffUser user = new StaffUser();
        user.setHotelId(request.hotelId());
        user.setUsername(username);
        user.setPasswordHash(PasswordHasher.hash(request.password()));
        user.setDisplayName(request.displayName().trim());
        user.setRole(role);
        user.setStatus(1);
        staffUserMapper.insert(user);
        log.info("创建员工账号: staffId={}, username={}, role={}, hotelId={}",
                user.getId(), username, role, request.hotelId());
        return toView(user);
    }

    @Override
    public List<StaffView> listStaff() {
        StaffContext.requireSuperAdmin();
        return staffUserMapper.selectList(new LambdaQueryWrapper<StaffUser>()
                        .orderByAsc(StaffUser::getId))
                .stream()
                .map(this::toView)
                .toList();
    }

    private StaffView toView(StaffUser user) {
        return new StaffView(user.getId(), user.getUsername(), user.getDisplayName(),
                user.getRole(), user.getHotelId());
    }
}
