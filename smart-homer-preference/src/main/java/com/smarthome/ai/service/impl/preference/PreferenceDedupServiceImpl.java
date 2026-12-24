package com.smarthome.ai.service.impl.preference;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.client.LlmClient;
import com.smarthome.ai.common.constant.KnowledgeConstants;
import com.smarthome.ai.config.GuestProperties;
import com.smarthome.ai.dto.llm.LlmChatResult;
import com.smarthome.ai.dto.llm.LlmMessage;
import com.smarthome.ai.entity.preference.GuestInsightCandidate;
import com.smarthome.ai.entity.preference.GuestPreference;
import com.smarthome.ai.mapper.preference.GuestInsightCandidateMapper;
import com.smarthome.ai.mapper.preference.GuestPreferenceMapper;
import com.smarthome.ai.service.preference.PreferenceDedupService;
import com.smarthome.ai.service.preference.PreferenceRelationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class PreferenceDedupServiceImpl implements PreferenceDedupService {

    private static final Logger log = LoggerFactory.getLogger(PreferenceDedupServiceImpl.class);

    private static final String PREFERENCE_ACTIVE = "ACTIVE";
    private static final String CANDIDATE_REJECTED = "REJECTED";
    private static final String CANDIDATE_MERGED = "MERGED";
    private static final Pattern NOISE = Pattern.compile("[\\s\\p{Punct}，。；：、！？（）【】《》“”‘’·]+");

    private static final String CONFIRM_SYSTEM_PROMPT = """
            你是酒店住客偏好去重判定器。只输出 JSON，不要输出解释。
            判断“已有偏好”和“新偏好”是否表达同一件事：
            - SAME：同一件事，可以合并
            - CONFLICT：同一对象但结论矛盾，例如“过敏”与“不过敏”
            - DIFFERENT：不是同一件事，或者粒度/关系不同
            注意：“对海鲜过敏”和“不喜欢吃海鲜”不是同一件事，输出 DIFFERENT。
            输出格式：{"result":"SAME|DIFFERENT|CONFLICT","reason":"简短原因"}
            """;

    private final GuestPreferenceMapper preferenceMapper;
    private final GuestInsightCandidateMapper candidateMapper;
    private final EmbeddingModel embeddingModel;
    private final LlmClient llmClient;
    private final GuestProperties properties;
    private final PreferenceRelationService relationService;
    private final ObjectMapper objectMapper;

    public PreferenceDedupServiceImpl(GuestPreferenceMapper preferenceMapper,
                                      GuestInsightCandidateMapper candidateMapper,
                                      EmbeddingModel embeddingModel,
                                      LlmClient llmClient,
                                      GuestProperties properties,
                                      PreferenceRelationService relationService,
                                      ObjectMapper objectMapper) {
        this.preferenceMapper = preferenceMapper;
        this.candidateMapper = candidateMapper;
        this.embeddingModel = embeddingModel;
        this.llmClient = llmClient;
        this.properties = properties;
        this.relationService = relationService;
        this.objectMapper = objectMapper;
    }

    @Override
    public DuplicateMatch check(Long guestId, String category, String sensitivity,
                                String content, String canonicalKey) {
        if (!properties.isDedupEnabled() || guestId == null || !StringUtils.hasText(content)) {
            return DuplicateMatch.none();
        }

        String canonical = canonicalize(category, content, canonicalKey);
        List<GuestPreference> active = activePreferences(guestId);

        for (GuestPreference preference : active) {
            if (canonical.equals(preference.getCanonicalKey())) {
                return match(STATUS_DUPLICATE, preference, BigDecimal.ONE, "CANONICAL", null);
            }
            String relation = relationService.infer(canonical, preference.getCanonicalKey());
            if (PreferenceRelationService.SPECIALIZATION.equals(relation)
                    || PreferenceRelationService.GENERALIZATION.equals(relation)) {
                return match(STATUS_SUSPECT, preference, BigDecimal.ONE, relation, relation);
            }
        }

        String candidateCanonical = canonical;
        Long candidateExists = candidateMapper.selectCount(new LambdaQueryWrapper<GuestInsightCandidate>()
                .eq(GuestInsightCandidate::getGuestId, guestId)
                .eq(GuestInsightCandidate::getCanonicalKey, candidateCanonical)
                .notIn(GuestInsightCandidate::getStatus, CANDIDATE_REJECTED, CANDIDATE_MERGED));
        if (candidateExists != null && candidateExists > 0) {
            return new DuplicateMatch(STATUS_CANDIDATE_DUPLICATE, null, BigDecimal.ONE,
                    "CANDIDATE_CANONICAL", null, null, null, null);
        }

        if (active.isEmpty()) {
            return DuplicateMatch.none();
        }

        float[] newVector = embed(content);
        if (newVector == null) {
            return DuplicateMatch.none();
        }

        GuestPreference best = null;
        double bestScore = -1.0;
        for (GuestPreference preference : active) {
            ensureEmbedding(preference);
            float[] vector = parseEmbedding(preference.getContentEmbedding());
            if (vector == null) {
                continue;
            }
            double score = cosine(newVector, vector);
            if (score > bestScore) {
                bestScore = score;
                best = preference;
            }
        }
        if (best == null || bestScore < properties.getDedupSuspectThreshold()) {
            return DuplicateMatch.none();
        }

        BigDecimal score = BigDecimal.valueOf(bestScore).setScale(4, RoundingMode.HALF_UP);
        if (!properties.isDedupConfirmEnabled()) {
            return match(STATUS_SUSPECT, best, score, "VECTOR_SIMILAR", null);
        }

        String decision = confirm(content, best.getContent());
        if ("SAME".equals(decision)) {
            return match(STATUS_SUSPECT, best, score, "MODEL_SAME", null);
        }
        if ("CONFLICT".equals(decision)) {
            return match(STATUS_CONFLICT, best, score, "MODEL_CONFLICT", null);
        }
        if ("DIFFERENT".equals(decision)) {
            return DuplicateMatch.none();
        }
        return match(STATUS_SUSPECT, best, score, "CONFIRM_UNAVAILABLE", null);
    }

    @Override
    public void fill(GuestPreference preference) {
        if (preference == null) {
            return;
        }
        preference.setCanonicalKey(canonicalize(preference.getCategory(),
                preference.getContent(), preference.getCanonicalKey()));
        if (!needsEmbedding(preference)) {
            return;
        }
        float[] vector = embed(preference.getContent());
        if (vector == null) {
            return;
        }
        preference.setContentEmbedding(toJson(vector));
        preference.setEmbeddingModel(KnowledgeConstants.EMBEDDING_MODEL);
        preference.setEmbeddingVersion(KnowledgeConstants.EMBEDDING_VERSION);
    }

    @Override
    public void refresh(GuestPreference preference) {
        if (preference == null) {
            return;
        }
        preference.setContentEmbedding(null);
        preference.setEmbeddingModel(null);
        preference.setEmbeddingVersion(null);
        fill(preference);
    }

    @Override
    public void ensureEmbedding(GuestPreference preference) {
        if (preference == null || !needsEmbedding(preference) || preference.getId() == null) {
            return;
        }
        fill(preference);
        if (StringUtils.hasText(preference.getContentEmbedding())) {
            preferenceMapper.updateById(preference);
        }
    }

    @Override
    public String canonicalize(String category, String content, String canonicalKey) {
        String base;
        if (StringUtils.hasText(canonicalKey)) {
            base = canonicalKey;
        } else if (StringUtils.hasText(category)) {
            base = category + ":" + (content == null ? "" : content);
        } else {
            base = content == null ? "" : content;
        }
        String normalized = NOISE.matcher(base.trim().toLowerCase(Locale.ROOT)).replaceAll("");
        return normalized.length() > 160 ? normalized.substring(0, 160) : normalized;
    }

    private List<GuestPreference> activePreferences(Long guestId) {
        return preferenceMapper.selectList(new LambdaQueryWrapper<GuestPreference>()
                .eq(GuestPreference::getGuestId, guestId)
                .eq(GuestPreference::getStatus, PREFERENCE_ACTIVE)
                .orderByDesc(GuestPreference::getId)
                .last("LIMIT " + Math.max(1, properties.getDedupMaxPreferences())));
    }

    private boolean needsEmbedding(GuestPreference preference) {
        return !StringUtils.hasText(preference.getContentEmbedding())
                || !KnowledgeConstants.EMBEDDING_MODEL.equals(preference.getEmbeddingModel())
                || !KnowledgeConstants.EMBEDDING_VERSION.equals(preference.getEmbeddingVersion());
    }

    private float[] embed(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        try {
            return embeddingModel.embed(text);
        } catch (Exception e) {
            log.warn("偏好向量计算失败，跳过去重: {}", e.getMessage());
            return null;
        }
    }

    private String confirm(String newContent, String existingContent) {
        try {
            String question = "已有偏好：" + existingContent + "\n新偏好：" + newContent;
            LlmChatResult result = llmClient.chatRaw(List.of(
                    LlmMessage.system(CONFIRM_SYSTEM_PROMPT),
                    LlmMessage.user(question)), 0.0);
            if (result == null || !StringUtils.hasText(result.content())) {
                return null;
            }
            String json = extractJson(result.content());
            ConfirmResponse response = objectMapper.readValue(json, ConfirmResponse.class);
            return response == null || response.result() == null
                    ? null : response.result().trim().toUpperCase(Locale.ROOT);
        } catch (Exception e) {
            log.warn("偏好二次确认失败，按疑似重复处理: {}", e.getMessage());
            return null;
        }
    }

    private String extractJson(String content) {
        String json = content.trim();
        int start = json.indexOf('{');
        int end = json.lastIndexOf('}');
        return start >= 0 && end > start ? json.substring(start, end + 1) : json;
    }

    private DuplicateMatch match(String status, GuestPreference target,
                                 BigDecimal score, String reason, String relation) {
        return new DuplicateMatch(status, target.getId(), score, reason, relation,
                target.getContent(), target.getCategory(), target.getSensitivity());
    }

    private double cosine(float[] a, float[] b) {
        if (a == null || b == null) {
            return 0.0;
        }
        int length = Math.min(a.length, b.length);
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = 0; i < length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        if (normA <= 0.0 || normB <= 0.0) {
            return 0.0;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    private String toJson(float[] vector) {
        try {
            return objectMapper.writeValueAsString(vector);
        } catch (Exception e) {
            log.warn("偏好向量序列化失败: {}", e.getMessage());
            return null;
        }
    }

    private float[] parseEmbedding(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return objectMapper.readValue(json, float[].class);
        } catch (Exception e) {
            log.warn("偏好向量解析失败: {}", e.getMessage());
            return null;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ConfirmResponse(String result, String reason) {
    }
}
