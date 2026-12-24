package com.smarthome.ai.service.impl.preference;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.common.security.SecondaryPasswordService;
import com.smarthome.ai.common.security.StaffContext;
import com.smarthome.ai.common.security.StaffPrincipal;
import com.smarthome.ai.common.util.GuestIdentityHasher;
import com.smarthome.ai.dto.req.preference.CreateGuestPreferenceRequest;
import com.smarthome.ai.dto.req.preference.UpdateGuestPreferenceRequest;
import com.smarthome.ai.dto.resp.preference.GuestPreferenceProfileView;
import com.smarthome.ai.dto.resp.preference.PreferenceView;
import com.smarthome.ai.entity.hotel.Guest;
import com.smarthome.ai.entity.preference.GuestPreference;
import com.smarthome.ai.entity.preference.GuestPreferenceHistory;
import com.smarthome.ai.mapper.hotel.GuestMapper;
import com.smarthome.ai.mapper.preference.GuestPreferenceHistoryMapper;
import com.smarthome.ai.mapper.preference.GuestPreferenceMapper;
import com.smarthome.ai.service.preference.GuestPreferenceAdminService;
import com.smarthome.ai.service.preference.PreferenceDedupService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

@Service
public class GuestPreferenceAdminServiceImpl implements GuestPreferenceAdminService {

    private static final Logger log = LoggerFactory.getLogger(GuestPreferenceAdminServiceImpl.class);

    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String STATUS_INACTIVE = "INACTIVE";
    private static final String SOURCE_MANUAL = "MANUAL";
    private static final String SENSITIVITY_NORMAL = "NORMAL";

    private final GuestMapper guestMapper;
    private final GuestPreferenceMapper preferenceMapper;
    private final GuestPreferenceHistoryMapper historyMapper;
    private final GuestIdentityHasher hasher;
    private final SecondaryPasswordService secondaryPasswordService;
    private final PreferenceDedupService dedupService;

    public GuestPreferenceAdminServiceImpl(GuestMapper guestMapper,
                                           GuestPreferenceMapper preferenceMapper,
                                           GuestPreferenceHistoryMapper historyMapper,
                                           GuestIdentityHasher hasher,
                                           SecondaryPasswordService secondaryPasswordService,
                                           PreferenceDedupService dedupService) {
        this.guestMapper = guestMapper;
        this.preferenceMapper = preferenceMapper;
        this.historyMapper = historyMapper;
        this.hasher = hasher;
        this.secondaryPasswordService = secondaryPasswordService;
        this.dedupService = dedupService;
    }

    @Override
    public GuestPreferenceProfileView lookup(String phone, String idCard, String secondaryPassword) {
        StaffContext.requireSuperAdmin();
        secondaryPasswordService.require(secondaryPassword);
        if (!hasher.isValidPhone(phone)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "手机号格式不正确");
        }

        String phoneHash = hasher.hashPhone(phone);
        String identity = idCard == null ? "" : idCard.trim().toUpperCase(Locale.ROOT);
        LambdaQueryWrapper<Guest> wrapper = new LambdaQueryWrapper<Guest>()
                .eq(Guest::getPhoneHash, phoneHash);
        if (identity.length() == 4 && identity.matches("\\d{4}")) {
            wrapper.eq(Guest::getIdCardLast4, identity);
        } else if (hasher.isValidIdCard(identity)) {
            wrapper.eq(Guest::getIdCardHash, hasher.hash(identity));
        } else {
            throw new BusinessException(ResultCode.PARAM_ERROR, "请填写完整身份证号或后四位");
        }

        Guest guest = guestMapper.selectOne(wrapper.orderByDesc(Guest::getId).last("LIMIT 1"));
        if (guest == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "没有找到对应的住客");
        }

        List<PreferenceView> preferences = preferenceMapper.selectList(
                        new LambdaQueryWrapper<GuestPreference>()
                                .eq(GuestPreference::getGuestId, guest.getId())
                                .eq(GuestPreference::getStatus, STATUS_ACTIVE)
                                .orderByDesc(GuestPreference::getId))
                .stream()
                .map(this::toView)
                .toList();

        return new GuestPreferenceProfileView(guest.getId(), guest.getDisplayName(),
                guest.getMemberNo(), guest.getIdCardLast4(), preferences);
    }

    @Override
    @Transactional
    public PreferenceView create(Long guestId, CreateGuestPreferenceRequest request,
                                 String secondaryPassword) {
        StaffPrincipal staff = StaffContext.requireSuperAdmin();
        secondaryPasswordService.require(secondaryPassword);
        Guest guest = guestMapper.selectById(guestId);
        if (guest == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "住客不存在");
        }

        String content = request.content() == null ? "" : request.content().strip();
        if (!StringUtils.hasText(content)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "偏好内容不能为空");
        }
        Long duplicate = preferenceMapper.selectCount(new LambdaQueryWrapper<GuestPreference>()
                .eq(GuestPreference::getGuestId, guestId)
                .eq(GuestPreference::getContent, content)
                .eq(GuestPreference::getStatus, STATUS_ACTIVE));
        if (duplicate != null && duplicate > 0) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "该偏好已存在");
        }

        String category = trimToNull(request.category());
        String canonical = dedupService.canonicalize(category, content, null);
        Long canonicalExists = preferenceMapper.selectCount(new LambdaQueryWrapper<GuestPreference>()
                .eq(GuestPreference::getGuestId, guestId)
                .eq(GuestPreference::getCanonicalKey, canonical)
                .eq(GuestPreference::getStatus, STATUS_ACTIVE));
        if (canonicalExists != null && canonicalExists > 0) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "该偏好与已有偏好标准键重复");
        }

        GuestPreference preference = new GuestPreference();
        preference.setHotelId(guest.getHotelId());
        preference.setGuestId(guestId);
        preference.setCategory(category);
        preference.setContent(content);
        preference.setCanonicalKey(canonical);
        preference.setConfidence(BigDecimal.ONE);
        preference.setSensitivity(normalizeSensitivity(request.sensitivity()));
        preference.setSourceType(SOURCE_MANUAL);
        preference.setSourceRef("admin:" + staff.staffId());
        preference.setStatus(STATUS_ACTIVE);
        preference.setValidFrom(LocalDateTime.now());
        preference.setCreatedBy(staff.staffId());
        dedupService.fill(preference);
        preferenceMapper.insert(preference);

        saveHistory(preference, null, content, "CREATE", staff.staffId());
        log.info("管理员新增住客偏好: guestId={}, preferenceId={}, staffId={}",
                guestId, preference.getId(), staff.staffId());
        return toView(preferenceMapper.selectById(preference.getId()));
    }

    @Override
    @Transactional
    public PreferenceView update(Long preferenceId, UpdateGuestPreferenceRequest request,
                                 String secondaryPassword) {
        StaffPrincipal staff = StaffContext.requireSuperAdmin();
        secondaryPasswordService.require(secondaryPassword);
        GuestPreference preference = preferenceMapper.selectById(preferenceId);
        if (preference == null || !STATUS_ACTIVE.equals(preference.getStatus())) {
            throw new BusinessException(ResultCode.NOT_FOUND, "偏好不存在或已失效");
        }

        String content = request.content() == null ? "" : request.content().strip();
        if (!StringUtils.hasText(content)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "偏好内容不能为空");
        }
        String oldContent = preference.getContent();
        boolean contentChanged = !content.equals(oldContent);
        preference.setContent(content);
        if (request.category() != null) {
            preference.setCategory(trimToNull(request.category()));
        }
        if (StringUtils.hasText(request.sensitivity())) {
            preference.setSensitivity(normalizeSensitivity(request.sensitivity()));
        }

        String canonical = dedupService.canonicalize(preference.getCategory(),
                preference.getContent(), null);
        Long canonicalExists = preferenceMapper.selectCount(new LambdaQueryWrapper<GuestPreference>()
                .eq(GuestPreference::getGuestId, preference.getGuestId())
                .eq(GuestPreference::getCanonicalKey, canonical)
                .eq(GuestPreference::getStatus, STATUS_ACTIVE)
                .ne(GuestPreference::getId, preferenceId));
        if (canonicalExists != null && canonicalExists > 0) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "该偏好与已有偏好标准键重复");
        }
        preference.setCanonicalKey(canonical);
        if (contentChanged) {
            dedupService.refresh(preference);
        } else {
            dedupService.fill(preference);
        }

        preferenceMapper.updateById(preference);
        saveHistory(preference, oldContent, content, "UPDATE", staff.staffId());
        log.info("管理员修改住客偏好: preferenceId={}, staffId={}", preferenceId, staff.staffId());
        return toView(preference);
    }

    @Override
    @Transactional
    public void delete(Long preferenceId, String secondaryPassword) {
        StaffPrincipal staff = StaffContext.requireSuperAdmin();
        secondaryPasswordService.require(secondaryPassword);
        GuestPreference preference = preferenceMapper.selectById(preferenceId);
        if (preference == null || !STATUS_ACTIVE.equals(preference.getStatus())) {
            throw new BusinessException(ResultCode.NOT_FOUND, "偏好不存在或已失效");
        }
        preference.setStatus(STATUS_INACTIVE);
        preference.setValidTo(LocalDateTime.now());
        preferenceMapper.updateById(preference);
        saveHistory(preference, preference.getContent(), null, "DELETE", staff.staffId());
        log.info("管理员删除住客偏好: preferenceId={}, staffId={}", preferenceId, staff.staffId());
    }

    private void saveHistory(GuestPreference preference, String oldContent,
                             String newContent, String changeType, Long staffId) {
        GuestPreferenceHistory history = new GuestPreferenceHistory();
        history.setPreferenceId(preference.getId());
        history.setGuestId(preference.getGuestId());
        history.setStayId(preference.getStayId());
        history.setOldContent(oldContent);
        history.setNewContent(newContent);
        history.setChangeType(changeType);
        history.setChangedBy(staffId);
        history.setChangedAt(LocalDateTime.now());
        historyMapper.insert(history);
    }

    private PreferenceView toView(GuestPreference preference) {
        return new PreferenceView(preference.getId(), preference.getStayId(),
                preference.getCategory(), preference.getContent(),
                preference.getCanonicalKey(), preference.getConfidence(),
                preference.getSensitivity(), preference.getSourceType(),
                preference.getCreatedAt());
    }

    private String normalizeSensitivity(String value) {
        if (!StringUtils.hasText(value)) {
            return SENSITIVITY_NORMAL;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (!"NORMAL".equals(normalized) && !"SENSITIVE".equals(normalized)
                && !"HIGH".equals(normalized)) {
            throw new BusinessException(ResultCode.PARAM_ERROR,
                    "sensitivity 只能是 NORMAL / SENSITIVE / HIGH");
        }
        return normalized;
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
