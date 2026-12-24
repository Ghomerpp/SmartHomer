package com.smarthome.ai.service.impl.preference;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.common.security.StaffContext;
import com.smarthome.ai.common.security.StaffPrincipal;
import com.smarthome.ai.dto.req.preference.CreateCandidateRequest;
import com.smarthome.ai.dto.req.preference.ReviewCandidateRequest;
import com.smarthome.ai.dto.resp.preference.PreferenceCandidateView;
import com.smarthome.ai.dto.resp.preference.PreferenceView;
import com.smarthome.ai.entity.hotel.Guest;
import com.smarthome.ai.entity.preference.GuestInsightCandidate;
import com.smarthome.ai.entity.preference.GuestPreference;
import com.smarthome.ai.entity.preference.GuestPreferenceHistory;
import com.smarthome.ai.entity.hotel.GuestStay;
import com.smarthome.ai.mapper.preference.GuestInsightCandidateMapper;
import com.smarthome.ai.mapper.hotel.GuestMapper;
import com.smarthome.ai.mapper.preference.GuestPreferenceHistoryMapper;
import com.smarthome.ai.mapper.preference.GuestPreferenceMapper;
import com.smarthome.ai.mapper.hotel.GuestStayMapper;
import com.smarthome.ai.service.preference.PreferenceCandidateService;
import com.smarthome.ai.service.preference.PreferenceDedupService;
import com.smarthome.ai.service.preference.PreferenceExtractionService;
import com.smarthome.ai.service.preference.PreferenceRelationService;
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
public class PreferenceCandidateServiceImpl implements PreferenceCandidateService {

    private static final Logger log = LoggerFactory.getLogger(PreferenceCandidateServiceImpl.class);

    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_APPROVED = "APPROVED";
    private static final String STATUS_REJECTED = "REJECTED";
    private static final String STATUS_GUEST_CONFIRMED = "GUEST_CONFIRMED";
    private static final String STATUS_MERGED = "MERGED";

    private static final String SENSITIVITY_NORMAL = "NORMAL";
    private static final String SENSITIVITY_SENSITIVE = "SENSITIVE";
    private static final String SENSITIVITY_HIGH = "HIGH";

    private final GuestInsightCandidateMapper candidateMapper;
    private final GuestPreferenceMapper preferenceMapper;
    private final GuestPreferenceHistoryMapper historyMapper;
    private final GuestStayMapper stayMapper;
    private final GuestMapper guestMapper;
    private final PreferenceExtractionService extractionService;
    private final PreferenceDedupService dedupService;
    private final ObjectMapper objectMapper;

    public PreferenceCandidateServiceImpl(GuestInsightCandidateMapper candidateMapper,
                                          GuestPreferenceMapper preferenceMapper,
                                          GuestPreferenceHistoryMapper historyMapper,
                                          GuestStayMapper stayMapper,
                                          GuestMapper guestMapper,
                                          PreferenceExtractionService extractionService,
                                          PreferenceDedupService dedupService,
                                          ObjectMapper objectMapper) {
        this.candidateMapper = candidateMapper;
        this.preferenceMapper = preferenceMapper;
        this.historyMapper = historyMapper;
        this.stayMapper = stayMapper;
        this.guestMapper = guestMapper;
        this.extractionService = extractionService;
        this.dedupService = dedupService;
        this.objectMapper = objectMapper;
    }

    @Override
    public PreferenceCandidateView createCandidate(CreateCandidateRequest request) {
        StaffContext.requireStaff();
        GuestStay stay = requireStay(request.stayId());
        StaffContext.requireHotelAccess(stay.getHotelId());

        String content = request.content() == null ? "" : request.content().strip();
        if (!StringUtils.hasText(content)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "偏好内容不能为空");
        }
        BigDecimal confidence = request.confidence() == null ? BigDecimal.ZERO : request.confidence();
        if (confidence.compareTo(BigDecimal.ONE) > 0 || confidence.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "confidence 必须在 0~1 之间");
        }
        String sensitivity = normalizeSensitivity(request.sensitivity());
        String sourceType = normalizeSource(request.sourceType());
        String status = STATUS_PENDING;

        GuestInsightCandidate candidate = new GuestInsightCandidate();
        candidate.setHotelId(stay.getHotelId());
        candidate.setGuestId(stay.getGuestId());
        candidate.setStayId(stay.getId());
        candidate.setCategory(trimToNull(request.category()));
        candidate.setContent(content);
        candidate.setCanonicalKey(dedupService.canonicalize(
                candidate.getCategory(), content, null));
        candidate.setDuplicateStatus(PreferenceDedupService.STATUS_NONE);
        candidate.setConfidence(confidence);
        candidate.setSensitivity(sensitivity);
        candidate.setEvidenceJson(request.evidenceJson());
        candidate.setSourceType(sourceType);
        candidate.setSourceMessageIds(request.sourceMessageIds());
        candidate.setStatus(status);
        candidate.setGuestConfirmed(0);
        candidateMapper.insert(candidate);
        log.info("创建偏好候选: id={}, stayId={}, status={}", candidate.getId(), stay.getId(), status);
        return toCandidateView(candidateMapper.selectById(candidate.getId()));
    }

    @Override
    public List<PreferenceCandidateView> listByStay(Long stayId) {
        StaffContext.requireStaff();
        GuestStay stay = requireStay(stayId);
        StaffContext.requireHotelAccess(stay.getHotelId());
        return candidateMapper.selectList(new LambdaQueryWrapper<GuestInsightCandidate>()
                        .eq(GuestInsightCandidate::getStayId, stayId)
                        .orderByAsc(GuestInsightCandidate::getId))
                .stream()
                .map(this::toCandidateView)
                .toList();
    }

    @Override
    @Transactional
    public PreferenceCandidateView review(Long candidateId, ReviewCandidateRequest request) {
        StaffPrincipal staff = StaffContext.requireSuperAdmin();
        GuestInsightCandidate candidate = candidateMapper.selectById(candidateId);
        if (candidate == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "偏好候选不存在");
        }
        if (Integer.valueOf(1).equals(candidate.getGuestConfirmed())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "该偏好已保存，不能再修改");
        }

        String action = request.action() == null ? "" : request.action().trim().toUpperCase(Locale.ROOT);
        if ("MERGE".equals(action)) {
            if (request.mergeIntoPreferenceId() == null) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "合并时必须指定目标偏好");
            }
            GuestPreference target = preferenceMapper.selectById(request.mergeIntoPreferenceId());
            if (target == null || !"ACTIVE".equals(target.getStatus())) {
                throw new BusinessException(ResultCode.NOT_FOUND, "目标偏好不存在或已失效");
            }
            if (!candidate.getGuestId().equals(target.getGuestId())) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "只能合并同一住客的偏好");
            }
            candidate.setReviewedBy(staff.staffId());
            candidate.setReviewedAt(LocalDateTime.now());
            candidate.setReviewNote(request.note());
            mergeCandidateIntoPreference(candidate, target, staff.staffId());
            candidateMapper.updateById(candidate);
            extractionService.onReviewCompleted(candidate.getStayId());
            log.info("经理合并偏好候选: id={}, targetPreferenceId={}, staffId={}",
                    candidateId, target.getId(), staff.staffId());
            return toCandidateView(candidateMapper.selectById(candidateId));
        }
        boolean activate;
        if ("APPROVE".equals(action)) {
            candidate.setStatus(STATUS_APPROVED);
            activate = true;
        } else if ("REJECT".equals(action)) {
            candidate.setStatus(STATUS_REJECTED);
            activate = false;
        } else if ("UPDATE".equals(action)) {
            if (!StringUtils.hasText(request.content())) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "修改候选时 content 不能为空");
            }
            candidate.setContent(request.content().strip());
            if (StringUtils.hasText(request.category())) {
                candidate.setCategory(request.category().trim());
            }
            if (StringUtils.hasText(request.sensitivity())) {
                candidate.setSensitivity(normalizeSensitivity(request.sensitivity()));
            }
            candidate.setCanonicalKey(null);
            candidate.setStatus(STATUS_APPROVED);
            activate = true;
        } else {
            throw new BusinessException(ResultCode.PARAM_ERROR, "action 只能是 APPROVE / REJECT / UPDATE");
        }

        candidate.setReviewedBy(staff.staffId());
        candidate.setReviewedAt(LocalDateTime.now());
        candidate.setReviewNote(request.note());
        if (activate) {
            activateCandidate(candidate);
        }
        candidateMapper.updateById(candidate);
        extractionService.onReviewCompleted(candidate.getStayId());
        log.info("经理复核偏好候选: id={}, action={}, staffId={}, activated={}",
                candidateId, action, staff.staffId(), activate);
        return toCandidateView(candidateMapper.selectById(candidateId));
    }

    @Override
    public List<PreferenceView> listPreferencesByGuest(Long guestId) {
        StaffContext.requireStaff();
        Guest guest = guestMapper.selectById(guestId);
        if (guest == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "住客不存在");
        }
        StaffContext.requireHotelAccess(guest.getHotelId());
        return preferenceMapper.selectList(new LambdaQueryWrapper<GuestPreference>()
                        .eq(GuestPreference::getGuestId, guestId)
                        .eq(GuestPreference::getStatus, "ACTIVE")
                        .orderByDesc(GuestPreference::getId))
                .stream()
                .map(this::toPreferenceView)
                .toList();
    }

    @Override
    public List<PreferenceCandidateView> listPending() {
        StaffContext.requireSuperAdmin();
        return candidateMapper.selectList(new LambdaQueryWrapper<GuestInsightCandidate>()
                        .eq(GuestInsightCandidate::getStatus, STATUS_PENDING)
                        .orderByAsc(GuestInsightCandidate::getId)
                        .last("LIMIT 50"))
                .stream()
                .map(this::toCandidateView)
                .toList();
    }

    /**
     * 经理通过后直接写入正式偏好；重复调用不会产生重复记录。
     * 如果同一住客已有相同标准键的生效偏好，则合并而不是新增。
     */
    private void activateCandidate(GuestInsightCandidate candidate) {
        String canonical = dedupService.canonicalize(candidate.getCategory(),
                candidate.getContent(), candidate.getCanonicalKey());
        candidate.setCanonicalKey(canonical);

        String sourceRef = "candidate:" + candidate.getId();
        Long exists = preferenceMapper.selectCount(new LambdaQueryWrapper<GuestPreference>()
                .eq(GuestPreference::getSourceRef, sourceRef));
        if (exists != null && exists > 0) {
            markConfirmed(candidate);
            return;
        }

        GuestPreference sameCanonical = preferenceMapper.selectOne(
                new LambdaQueryWrapper<GuestPreference>()
                        .eq(GuestPreference::getGuestId, candidate.getGuestId())
                        .eq(GuestPreference::getCanonicalKey, canonical)
                        .eq(GuestPreference::getStatus, "ACTIVE")
                        .last("LIMIT 1"));
        if (sameCanonical != null) {
            mergeCandidateIntoPreference(candidate, sameCanonical, candidate.getReviewedBy());
            return;
        }

        GuestPreference preference = new GuestPreference();
        preference.setHotelId(candidate.getHotelId());
        preference.setGuestId(candidate.getGuestId());
        preference.setStayId(candidate.getStayId());
        preference.setCategory(candidate.getCategory());
        preference.setContent(candidate.getContent());
        preference.setCanonicalKey(canonical);
        preference.setConfidence(candidate.getConfidence());
        preference.setSensitivity(candidate.getSensitivity());
        preference.setEvidenceJson(candidate.getEvidenceJson());
        preference.setSourceType(candidate.getSourceType());
        preference.setSourceRef(sourceRef);
        preference.setStatus("ACTIVE");
        preference.setValidFrom(LocalDateTime.now());
        dedupService.fill(preference);
        preferenceMapper.insert(preference);

        GuestPreferenceHistory history = new GuestPreferenceHistory();
        history.setPreferenceId(preference.getId());
        history.setGuestId(candidate.getGuestId());
        history.setStayId(candidate.getStayId());
        history.setNewContent(candidate.getContent());
        history.setChangeType("CREATE");
        historyMapper.insert(history);
        markConfirmed(candidate);
    }

    private void markConfirmed(GuestInsightCandidate candidate) {
        candidate.setGuestConfirmed(1);
        candidate.setGuestConfirmedAt(LocalDateTime.now());
        candidate.setStatus(STATUS_GUEST_CONFIRMED);
    }

    private void mergeCandidateIntoPreference(GuestInsightCandidate candidate,
                                             GuestPreference target,
                                             Long staffId) {
        String oldContent = target.getContent();
        target.setEvidenceJson(mergeEvidence(target.getEvidenceJson(), candidate.getEvidenceJson()));
        BigDecimal confidence = target.getConfidence() == null
                ? candidate.getConfidence() : target.getConfidence();
        if (candidate.getConfidence() != null
                && (confidence == null || candidate.getConfidence().compareTo(confidence) > 0)) {
            confidence = candidate.getConfidence();
        }
        target.setConfidence(confidence);
        if (stricter(candidate.getSensitivity(), target.getSensitivity())) {
            target.setSensitivity(candidate.getSensitivity());
        }
        // 新偏好更宽泛时，正式偏好升级为更宽泛的表述；更具体时保留原有宽泛表述
        if (PreferenceRelationService.GENERALIZATION.equals(candidate.getDuplicateRelation())
                && StringUtils.hasText(candidate.getContent())) {
            target.setContent(candidate.getContent());
            target.setCanonicalKey(candidate.getCanonicalKey());
            if (StringUtils.hasText(candidate.getCategory())) {
                target.setCategory(candidate.getCategory());
            }
            dedupService.refresh(target);
        }
        preferenceMapper.updateById(target);

        GuestPreferenceHistory history = new GuestPreferenceHistory();
        history.setPreferenceId(target.getId());
        history.setGuestId(target.getGuestId());
        history.setStayId(candidate.getStayId());
        history.setOldContent(oldContent);
        history.setNewContent(target.getContent());
        history.setChangeType("MERGE");
        history.setChangedBy(staffId);
        historyMapper.insert(history);

        candidate.setDuplicateOf(target.getId());
        candidate.setDuplicateStatus(STATUS_MERGED);
        candidate.setGuestConfirmed(1);
        candidate.setGuestConfirmedAt(LocalDateTime.now());
        candidate.setStatus(STATUS_MERGED);
    }

    private boolean stricter(String candidateSensitivity, String targetSensitivity) {
        return rank(candidateSensitivity) > rank(targetSensitivity);
    }

    private int rank(String sensitivity) {
        if (SENSITIVITY_HIGH.equals(sensitivity)) {
            return 3;
        }
        if (SENSITIVITY_SENSITIVE.equals(sensitivity)) {
            return 2;
        }
        return 1;
    }

    private String mergeEvidence(String oldJson, String newJson) {
        ArrayNode merged = objectMapper.createArrayNode();
        appendEvidence(oldJson, merged);
        appendEvidence(newJson, merged);
        if (merged.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(merged);
        } catch (Exception e) {
            return oldJson;
        }
    }

    private void appendEvidence(String json, ArrayNode target) {
        if (!StringUtils.hasText(json)) {
            return;
        }
        try {
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (JsonNode existing : target) {
                seen.add(existing.toString());
            }
            JsonNode node = objectMapper.readTree(json);
            if (node != null && node.isArray()) {
                for (JsonNode item : node) {
                    if (seen.add(item.toString())) {
                        target.add(item);
                    }
                }
            } else if (node != null && seen.add(node.toString())) {
                target.add(node);
            }
        } catch (Exception e) {
            // 旧的证据不是合法 JSON 时忽略，避免阻断合并
        }
    }

    private GuestStay requireStay(Long stayId) {
        if (stayId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "stayId 不能为空");
        }
        GuestStay stay = stayMapper.selectById(stayId);
        if (stay == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "入住记录不存在");
        }
        return stay;
    }

    private String normalizeSensitivity(String value) {
        if (!StringUtils.hasText(value)) {
            return SENSITIVITY_NORMAL;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (!SENSITIVITY_NORMAL.equals(normalized)
                && !SENSITIVITY_SENSITIVE.equals(normalized)
                && !SENSITIVITY_HIGH.equals(normalized)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "sensitivity 只能是 NORMAL / SENSITIVE / HIGH");
        }
        return normalized;
    }

    private String normalizeSource(String value) {
        if (!StringUtils.hasText(value)) {
            return "CHAT";
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (!List.of("CHAT", "VOICE", "STAFF", "PMS").contains(normalized)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "sourceType 只能是 CHAT / VOICE / STAFF / PMS");
        }
        return normalized;
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private PreferenceCandidateView toCandidateView(GuestInsightCandidate c) {
        GuestPreference duplicate = c.getDuplicateOf() == null
                ? null : preferenceMapper.selectById(c.getDuplicateOf());
        return new PreferenceCandidateView(
                c.getId(), c.getStayId(), c.getGuestId(), c.getCategory(), c.getContent(),
                c.getCanonicalKey(), c.getConfidence(), c.getSensitivity(), c.getEvidenceJson(),
                c.getSourceType(), c.getStatus(), Integer.valueOf(1).equals(c.getGuestConfirmed()),
                c.getGuestConfirmedAt(), c.getReviewedBy(), c.getReviewedAt(),
                c.getReviewNote(),
                c.getDuplicateStatus() == null ? PreferenceDedupService.STATUS_NONE : c.getDuplicateStatus(),
                c.getDuplicateOf(), c.getDuplicateScore(), c.getDuplicateReason(),
                c.getDuplicateRelation(),
                duplicate == null ? null : duplicate.getContent(),
                duplicate == null ? null : duplicate.getCategory(),
                c.getCreatedAt());
    }

    private PreferenceView toPreferenceView(GuestPreference p) {
        return new PreferenceView(p.getId(), p.getStayId(), p.getCategory(), p.getContent(),
                p.getCanonicalKey(), p.getConfidence(), p.getSensitivity(),
                p.getSourceType(), p.getCreatedAt());
    }
}
