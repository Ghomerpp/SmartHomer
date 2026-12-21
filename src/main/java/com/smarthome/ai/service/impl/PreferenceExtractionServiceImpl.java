package com.smarthome.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.client.LlmClient;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.common.security.StaffContext;
import com.smarthome.ai.config.GuestProperties;
import com.smarthome.ai.config.LlmConfigService;
import com.smarthome.ai.config.LlmSettings;
import com.smarthome.ai.dto.llm.LlmChatResult;
import com.smarthome.ai.dto.llm.LlmMessage;
import com.smarthome.ai.entity.ChatMessage;
import com.smarthome.ai.entity.ChatSession;
import com.smarthome.ai.entity.GuestInsightCandidate;
import com.smarthome.ai.entity.GuestPreference;
import com.smarthome.ai.entity.GuestStay;
import com.smarthome.ai.entity.PreferenceExtractionJob;
import com.smarthome.ai.entity.StayDataRetention;
import com.smarthome.ai.mapper.ChatMessageMapper;
import com.smarthome.ai.mapper.ChatSessionMapper;
import com.smarthome.ai.mapper.GuestInsightCandidateMapper;
import com.smarthome.ai.mapper.GuestPreferenceMapper;
import com.smarthome.ai.mapper.GuestStayMapper;
import com.smarthome.ai.mapper.PreferenceExtractionJobMapper;
import com.smarthome.ai.mapper.StayDataRetentionMapper;
import com.smarthome.ai.service.PreferenceDedupService;
import com.smarthome.ai.service.PreferenceExtractionService;
import com.smarthome.ai.service.PreferenceRelationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class PreferenceExtractionServiceImpl implements PreferenceExtractionService {

    private static final Logger log = LoggerFactory.getLogger(PreferenceExtractionServiceImpl.class);

    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_RUNNING = "RUNNING";
    private static final String STATUS_DONE = "DONE";
    private static final String STATUS_WAITING_REVIEW = "WAITING_REVIEW";
    private static final String STATUS_FAILED = "FAILED";

    private static final String CANDIDATE_PENDING = "PENDING";

    private static final String SENSITIVITY_NORMAL = "NORMAL";
    private static final String SENSITIVITY_SENSITIVE = "SENSITIVE";
    private static final String SENSITIVITY_HIGH = "HIGH";
    private static final String PROMPT_VERSION = "v1";

    private static final String EXTRACTION_SYSTEM_PROMPT = """
            你是酒店住客偏好抽取器。只输出 JSON，不要输出解释、Markdown 或代码块。
            规则：
            1. 只分析 role=user 的消息。assistant 的消息是助手复述，不能作为偏好来源或证据。
            2. 只抽取住客明确表达过的内容，不推断、不补全、不猜测。
            3. 每条偏好必须有 evidence：住客原话中的连续片段，必须能在 user 消息原文中找到。
            4. 同一含义只输出一条，合并近义表达，不要输出重复或近似重复的偏好。
            5. confidence 是 0 到 1 的数字，不确定就降低。
            6. sensitivity 只能是 NORMAL、SENSITIVE、HIGH。涉及健康、过敏、安全、未成年人、特殊服务的要求用 HIGH。
            7. 没有原文支撑的内容不要输出。
            8. 输出 canonicalKey，格式为“关系:对象”，使用简短稳定的中文词，例如“过敏:海鲜”“饮食:不吃辣”“房间:靠窗”。
            9. 如果新偏好与“已有正式偏好”中的某一条是同一件事，把对应 ID 填到 duplicateOf；否则 duplicateOf 为 null。
            10. 不要因为措辞不同就输出两条；同义表达必须合并。
            11. 如果同一住客的过敏对象存在上下位关系，例如 虾 ⊂ 海鲜 ⊂ 海产品，合并为更宽泛的一条，并在 evidence 中保留所有原话；不要输出多条上下位重复。
            输出格式：
            {"insights":[{"category":"餐饮","content":"住客希望早餐在 07:30","canonicalKey":"饮食:早餐时间","duplicateOf":null,"confidence":0.95,"sensitivity":"NORMAL","evidence":"我明天七点半吃早餐","sourceMessageIds":[123]}]}
            """;

    private final GuestProperties properties;
    private final PreferenceExtractionJobMapper jobMapper;
    private final GuestStayMapper stayMapper;
    private final ChatSessionMapper chatSessionMapper;
    private final ChatMessageMapper chatMessageMapper;
    private final GuestInsightCandidateMapper candidateMapper;
    private final GuestPreferenceMapper preferenceMapper;
    private final StayDataRetentionMapper retentionMapper;
    private final LlmClient llmClient;
    private final LlmConfigService llmConfigService;
    private final PreferenceDedupService dedupService;
    private final PreferenceRelationService relationService;
    private final ObjectMapper objectMapper;

    public PreferenceExtractionServiceImpl(GuestProperties properties,
                                           PreferenceExtractionJobMapper jobMapper,
                                           GuestStayMapper stayMapper,
                                           ChatSessionMapper chatSessionMapper,
                                           ChatMessageMapper chatMessageMapper,
                                           GuestInsightCandidateMapper candidateMapper,
                                           GuestPreferenceMapper preferenceMapper,
                                           StayDataRetentionMapper retentionMapper,
                                           LlmClient llmClient,
                                           LlmConfigService llmConfigService,
                                           PreferenceDedupService dedupService,
                                           PreferenceRelationService relationService,
                                           ObjectMapper objectMapper) {
        this.properties = properties;
        this.jobMapper = jobMapper;
        this.stayMapper = stayMapper;
        this.chatSessionMapper = chatSessionMapper;
        this.chatMessageMapper = chatMessageMapper;
        this.candidateMapper = candidateMapper;
        this.preferenceMapper = preferenceMapper;
        this.retentionMapper = retentionMapper;
        this.llmClient = llmClient;
        this.llmConfigService = llmConfigService;
        this.dedupService = dedupService;
        this.relationService = relationService;
        this.objectMapper = objectMapper;
    }

    @Override
    public void extractNow(Long stayId) {
        StaffContext.requireSuperAdmin();
        GuestStay stay = stayMapper.selectById(stayId);
        if (stay == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "入住记录不存在");
        }
        int totalNights = totalNightsForGuest(stay.getGuestId());
        if (totalNights < properties.getExtractMinNights()) {
            throw new BusinessException(ResultCode.PARAM_ERROR,
                    "住客累计入住晚数不足 " + properties.getExtractMinNights() + " 晚，不抽取偏好");
        }

        PreferenceExtractionJob job = jobMapper.selectOne(
                new LambdaQueryWrapper<PreferenceExtractionJob>()
                        .eq(PreferenceExtractionJob::getStayId, stayId));
        if (job == null) {
            job = new PreferenceExtractionJob();
            job.setHotelId(stay.getHotelId());
            job.setGuestId(stay.getGuestId());
            job.setStayId(stayId);
            job.setNights(totalNights);
            job.setStatus(STATUS_PENDING);
            job.setAttempts(0);
            jobMapper.insert(job);
        } else if (STATUS_FAILED.equals(job.getStatus())) {
            jobMapper.update(null, new LambdaUpdateWrapper<PreferenceExtractionJob>()
                    .eq(PreferenceExtractionJob::getId, job.getId())
                    .set(PreferenceExtractionJob::getStatus, STATUS_PENDING)
                    .set(PreferenceExtractionJob::getAttempts, 0)
                    .set(PreferenceExtractionJob::getLastError, null));
        } else if (!STATUS_PENDING.equals(job.getStatus())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "该入住已有抽取任务或结果");
        }

        runJob(job.getId());
    }

    @Override
    public void runJob(Long jobId) {
        int claimed = jobMapper.update(null, new LambdaUpdateWrapper<PreferenceExtractionJob>()
                .eq(PreferenceExtractionJob::getId, jobId)
                .eq(PreferenceExtractionJob::getStatus, STATUS_PENDING)
                .set(PreferenceExtractionJob::getStatus, STATUS_RUNNING)
                .set(PreferenceExtractionJob::getStartedAt, LocalDateTime.now())
                .setSql("attempts = attempts + 1"));
        if (claimed == 0) {
            return;
        }

        PreferenceExtractionJob job = jobMapper.selectById(jobId);
        try {
            extract(job);
        } catch (Exception e) {
            handleFailure(jobId, e);
        }
    }

    @Override
    public void onReviewCompleted(Long stayId) {
        if (stayId == null) {
            return;
        }
        Long pending = candidateMapper.selectCount(new LambdaQueryWrapper<GuestInsightCandidate>()
                .eq(GuestInsightCandidate::getStayId, stayId)
                .eq(GuestInsightCandidate::getStatus, CANDIDATE_PENDING));
        if (pending != null && pending > 0) {
            return;
        }
        jobMapper.update(null, new LambdaUpdateWrapper<PreferenceExtractionJob>()
                .eq(PreferenceExtractionJob::getStayId, stayId)
                .set(PreferenceExtractionJob::getStatus, STATUS_DONE)
                .set(PreferenceExtractionJob::getFinishedAt, LocalDateTime.now()));
        purgeRawConversation(stayId);
        log.info("复核完成，已无待处理偏好，关闭任务并清理原始对话: stayId={}", stayId);
    }

    private void extract(PreferenceExtractionJob job) {
        GuestStay stay = stayMapper.selectById(job.getStayId());
        if (stay == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "入住记录不存在");
        }

        List<ChatSession> sessions = chatSessionMapper.selectList(
                new LambdaQueryWrapper<ChatSession>()
                        .eq(ChatSession::getGuestStayId, stay.getId()));
        if (sessions == null || sessions.isEmpty()) {
            finish(job, STATUS_DONE, 0, 0);
            purgeRawConversation(stay.getId());
            log.info("偏好抽取跳过：没有绑定会话, stayId={}", stay.getId());
            return;
        }

        List<String> sessionIds = sessions.stream().map(ChatSession::getSessionId).toList();
        List<ChatMessage> rows = new ArrayList<>(chatMessageMapper.selectList(
                new LambdaQueryWrapper<ChatMessage>()
                        .in(ChatMessage::getSessionId, sessionIds)
                        .eq(ChatMessage::getRole, "user")
                        .orderByDesc(ChatMessage::getCreatedAt)
                        .orderByDesc(ChatMessage::getId)
                        .last("LIMIT " + properties.getExtractMaxMessages())));
        rows.removeIf(row -> !StringUtils.hasText(row.getContent()));
        java.util.Collections.reverse(rows);

        List<TranscriptLine> lines = new ArrayList<>();
        int totalChars = 0;
        for (ChatMessage row : rows) {
            TranscriptLine line = new TranscriptLine(row.getId(), row.getRole(), row.getContent());
            lines.add(line);
            totalChars += line.text().length();
        }
        while (totalChars > properties.getExtractMaxChars() && lines.size() > 1) {
            totalChars -= lines.remove(0).text().length();
        }
        if (lines.isEmpty()) {
            finish(job, STATUS_DONE, 0, 0);
            purgeRawConversation(stay.getId());
            return;
        }

        StringBuilder transcript = new StringBuilder();
        Set<Long> validMessageIds = new HashSet<>();
        for (TranscriptLine line : lines) {
            transcript.append("[id=").append(line.id()).append("][")
                    .append(line.role()).append("] ").append(line.text()).append('\n');
            validMessageIds.add(line.id());
        }

        List<GuestPreference> existingPreferences = preferenceMapper.selectList(
                new LambdaQueryWrapper<GuestPreference>()
                        .eq(GuestPreference::getGuestId, stay.getGuestId())
                        .eq(GuestPreference::getStatus, "ACTIVE")
                        .orderByDesc(GuestPreference::getId)
                        .last("LIMIT 50"));
        java.util.Map<Long, GuestPreference> existingById = new java.util.HashMap<>();
        for (GuestPreference preference : existingPreferences) {
            existingById.put(preference.getId(), preference);
        }

        String userPrompt = transcript.toString() + "\n\n" + buildExistingPreferencePrompt(existingPreferences);
        List<LlmMessage> messages = List.of(
                LlmMessage.system(EXTRACTION_SYSTEM_PROMPT),
                LlmMessage.user(userPrompt));

        LlmChatResult result = llmClient.chatRaw(messages, properties.getExtractTemperature());
        if (result == null || !StringUtils.hasText(result.content())) {
            throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "模型没有返回偏好抽取结果");
        }

        ExtractionResponse response = parse(result.content());
        List<ExtractionItem> items = response == null || response.insights() == null
                ? List.of() : response.insights();
        if (items.isEmpty()) {
            finish(job, STATUS_DONE, 0, 0);
            purgeRawConversation(stay.getId());
            return;
        }

        String normalizedTranscript = normalize(transcript.toString());
        int inserted = 0;
        int pending = 0;
        Set<String> seen = new HashSet<>();

        for (ExtractionItem item : items) {
            if (item == null || !StringUtils.hasText(item.content())
                    || !StringUtils.hasText(item.evidence())) {
                continue;
            }
            String content = item.content().strip();
            String category = StringUtils.hasText(item.category()) ? item.category().strip() : null;
            String sensitivity = normalizeSensitivity(item.sensitivity());
            String canonical = dedupService.canonicalize(category, content, item.canonicalKey());
            if (!StringUtils.hasText(canonical) || !seen.add(canonical)) {
                continue;
            }
            String evidence = item.evidence().strip();
            if (evidence.length() < 2 || !normalizedTranscript.contains(normalize(evidence))) {
                log.debug("丢弃没有原文支撑的偏好: {}", content);
                continue;
            }
            Long activePreference = preferenceMapper.selectCount(
                    new LambdaQueryWrapper<GuestPreference>()
                            .eq(GuestPreference::getGuestId, stay.getGuestId())
                            .eq(GuestPreference::getContent, content)
                            .eq(GuestPreference::getStatus, "ACTIVE"));
            if (activePreference != null && activePreference > 0) {
                continue;
            }
            Long exists = candidateMapper.selectCount(
                    new LambdaQueryWrapper<GuestInsightCandidate>()
                            .eq(GuestInsightCandidate::getGuestId, stay.getGuestId())
                            .eq(GuestInsightCandidate::getContent, content)
                            .notIn(GuestInsightCandidate::getStatus, "REJECTED", "MERGED"));
            if (exists != null && exists > 0) {
                continue;
            }

            BigDecimal confidence = item.confidence() == null ? BigDecimal.ZERO : item.confidence();
            if (confidence.compareTo(BigDecimal.ONE) > 0) {
                confidence = BigDecimal.ONE;
            }
            if (confidence.compareTo(BigDecimal.ZERO) < 0) {
                confidence = BigDecimal.ZERO;
            }

            PreferenceDedupService.DuplicateMatch duplicate = null;
            if (item.duplicateOf() != null) {
                GuestPreference target = existingById.get(item.duplicateOf());
                if (target != null) {
                    if (!SENSITIVITY_HIGH.equals(sensitivity)) {
                        log.info("模型判定与已有偏好重复，跳过: guestId={}, existingId={}, content={}",
                                stay.getGuestId(), target.getId(), content);
                        continue;
                    }
                    String relation = relationService.infer(canonical, target.getCanonicalKey());
                    duplicate = new PreferenceDedupService.DuplicateMatch(
                            PreferenceDedupService.STATUS_SUSPECT,
                            target.getId(), BigDecimal.ONE, "MODEL_DUPLICATE", relation,
                            target.getContent(), target.getCategory(), target.getSensitivity());
                }
            }
            if (duplicate == null) {
                duplicate = dedupService.check(stay.getGuestId(), category, sensitivity,
                        content, canonical);
            }
            if (PreferenceDedupService.STATUS_CANDIDATE_DUPLICATE.equals(duplicate.status())) {
                continue;
            }
            if (PreferenceDedupService.STATUS_DUPLICATE.equals(duplicate.status())) {
                if (!SENSITIVITY_HIGH.equals(sensitivity)) {
                    log.info("标准键命中已有偏好，跳过: guestId={}, existingId={}, content={}",
                            stay.getGuestId(), duplicate.duplicateOf(), content);
                    continue;
                }
                duplicate = new PreferenceDedupService.DuplicateMatch(
                        PreferenceDedupService.STATUS_SUSPECT,
                        duplicate.duplicateOf(), BigDecimal.ONE, "CANONICAL_HIGH",
                        duplicate.relation(), duplicate.targetContent(),
                        duplicate.targetCategory(), duplicate.targetSensitivity());
            }

            GuestInsightCandidate candidate = new GuestInsightCandidate();
            candidate.setHotelId(stay.getHotelId());
            candidate.setGuestId(stay.getGuestId());
            candidate.setStayId(stay.getId());
            candidate.setCategory(category);
            candidate.setContent(content);
            candidate.setCanonicalKey(canonical);
            candidate.setDuplicateOf(duplicate.duplicateOf());
            candidate.setDuplicateScore(duplicate.score());
            candidate.setDuplicateStatus(duplicate.status());
            candidate.setDuplicateReason(duplicate.reason());
            candidate.setDuplicateRelation(duplicate.relation());
            candidate.setConfidence(confidence);
            candidate.setSensitivity(sensitivity);
            candidate.setEvidenceJson(toEvidenceJson(evidence));
            candidate.setSourceType("CHAT");
            candidate.setSourceMessageIds(validSourceIds(item.sourceMessageIds(), validMessageIds));
            candidate.setStatus(CANDIDATE_PENDING);
            candidate.setGuestConfirmed(0);
            candidateMapper.insert(candidate);
            inserted++;
            pending++;
        }

        finish(job, pending > 0 ? STATUS_WAITING_REVIEW : STATUS_DONE, inserted, pending);
        if (pending == 0) {
            purgeRawConversation(stay.getId());
        }
        log.info("偏好抽取完成: stayId={}, inserted={}, pendingReview={}", stay.getId(), inserted, pending);
    }

    /**
     * 没有需要复核的偏好时，立即清理该入住的原始对话。
     * 有 PENDING 候选时保留原文，供经理查看证据。
     */
    private void purgeRawConversation(Long stayId) {
        List<ChatSession> sessions = chatSessionMapper.selectList(
                new LambdaQueryWrapper<ChatSession>()
                        .eq(ChatSession::getGuestStayId, stayId));
        if (sessions != null && !sessions.isEmpty()) {
            List<String> sessionIds = sessions.stream().map(ChatSession::getSessionId).toList();
            chatMessageMapper.delete(new LambdaQueryWrapper<ChatMessage>()
                    .in(ChatMessage::getSessionId, sessionIds));
            chatSessionMapper.delete(new LambdaQueryWrapper<ChatSession>()
                    .in(ChatSession::getSessionId, sessionIds));
        }
        retentionMapper.update(null, new LambdaUpdateWrapper<StayDataRetention>()
                .eq(StayDataRetention::getStayId, stayId)
                .set(StayDataRetention::getStatus, "PURGED")
                .set(StayDataRetention::getProcessedAt, LocalDateTime.now())
                .set(StayDataRetention::getNote, "偏好总结完成且无可复核项，已清理原始对话"));
        log.info("已清理入住原始对话: stayId={}, sessions={}", stayId,
                sessions == null ? 0 : sessions.size());
    }

    private void finish(PreferenceExtractionJob job, String status, int inserted, int pending) {
        LlmSettings settings = llmConfigService.current();
        jobMapper.update(null, new LambdaUpdateWrapper<PreferenceExtractionJob>()
                .eq(PreferenceExtractionJob::getId, job.getId())
                .set(PreferenceExtractionJob::getStatus, status)
                .set(PreferenceExtractionJob::getModel, settings.provider() + ":" + settings.model())
                .set(PreferenceExtractionJob::getPromptVersion, PROMPT_VERSION)
                .set(PreferenceExtractionJob::getFinishedAt, LocalDateTime.now())
                .set(PreferenceExtractionJob::getLastError, null));
    }

    private void handleFailure(Long jobId, Exception e) {
        PreferenceExtractionJob job = jobMapper.selectById(jobId);
        if (job == null) {
            return;
        }
        int attempts = job.getAttempts() == null ? 1 : job.getAttempts();
        boolean exhausted = attempts >= properties.getExtractMaxAttempts();
        String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        if (message.length() > 1000) {
            message = message.substring(0, 1000);
        }
        jobMapper.update(null, new LambdaUpdateWrapper<PreferenceExtractionJob>()
                .eq(PreferenceExtractionJob::getId, jobId)
                .set(PreferenceExtractionJob::getStatus, exhausted ? STATUS_FAILED : STATUS_PENDING)
                .set(PreferenceExtractionJob::getLastError, message)
                .set(exhausted, PreferenceExtractionJob::getFinishedAt, LocalDateTime.now()));
        log.error("偏好抽取失败: jobId={}, attempts={}, error={}", jobId, attempts, message, e);
    }

    private ExtractionResponse parse(String content) {
        String json = content.strip();
        int start = json.indexOf('{');
        int end = json.lastIndexOf('}');
        if (start >= 0 && end > start) {
            json = json.substring(start, end + 1);
        }
        try {
            return objectMapper.readValue(json, ExtractionResponse.class);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "偏好抽取结果不是合法 JSON", e);
        }
    }

    private String validSourceIds(List<Object> ids, Set<Long> validIds) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        List<String> values = new ArrayList<>();
        for (Object id : ids) {
            try {
                long value = Long.parseLong(String.valueOf(id));
                if (validIds.contains(value)) {
                    values.add(String.valueOf(value));
                }
            } catch (NumberFormatException ignored) {
                // 模型可能返回非数字 ID，忽略
            }
        }
        return values.isEmpty() ? null : String.join(",", values);
    }

    private String toEvidenceJson(String evidence) {
        try {
            return objectMapper.writeValueAsString(List.of(evidence));
        } catch (Exception e) {
            return null;
        }
    }

    private String normalizeSensitivity(String value) {
        if (!StringUtils.hasText(value)) {
            return SENSITIVITY_NORMAL;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (!SENSITIVITY_NORMAL.equals(normalized)
                && !SENSITIVITY_SENSITIVE.equals(normalized)
                && !SENSITIVITY_HIGH.equals(normalized)) {
            return SENSITIVITY_NORMAL;
        }
        return normalized;
    }

    private String buildExistingPreferencePrompt(List<GuestPreference> preferences) {
        if (preferences == null || preferences.isEmpty()) {
            return "已有正式偏好：暂无。";
        }
        StringBuilder builder = new StringBuilder("已有正式偏好（用于判断重复，不要重复输出同义内容）：\n");
        for (GuestPreference preference : preferences) {
            if (!StringUtils.hasText(preference.getContent())) {
                continue;
            }
            builder.append("- [").append(preference.getId()).append("] ")
                    .append(preference.getContent().trim());
            if (StringUtils.hasText(preference.getCategory())) {
                builder.append("（分类：").append(preference.getCategory()).append("）");
            }
            if (StringUtils.hasText(preference.getSensitivity())) {
                builder.append("（敏感度：").append(preference.getSensitivity()).append("）");
            }
            builder.append('\n');
        }
        return builder.toString();
    }

    private String normalize(String value) {
        return value == null ? "" : value.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    private int nights(LocalDateTime checkInAt, LocalDateTime checkOutAt) {
        if (checkInAt == null || checkOutAt == null) {
            return 0;
        }
        long days = ChronoUnit.DAYS.between(checkInAt.toLocalDate(), checkOutAt.toLocalDate());
        return (int) Math.max(1, days);
    }

    private int totalNightsForGuest(Long guestId) {
        if (guestId == null) {
            return 0;
        }
        List<GuestStay> stays = stayMapper.selectList(new LambdaQueryWrapper<GuestStay>()
                .eq(GuestStay::getGuestId, guestId));
        if (stays == null || stays.isEmpty()) {
            return 0;
        }
        LocalDateTime now = LocalDateTime.now();
        int total = 0;
        for (GuestStay item : stays) {
            if (item.getCheckInAt() == null) {
                continue;
            }
            LocalDateTime end = item.getCheckOutAt() == null ? now : item.getCheckOutAt();
            total += nights(item.getCheckInAt(), end);
        }
        return total;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ExtractionResponse(List<ExtractionItem> insights) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ExtractionItem(String category,
                                  String content,
                                  String canonicalKey,
                                  Long duplicateOf,
                                  BigDecimal confidence,
                                  String sensitivity,
                                  String evidence,
                                  List<Object> sourceMessageIds) {
    }

    private record TranscriptLine(Long id, String role, String text) {
    }
}
