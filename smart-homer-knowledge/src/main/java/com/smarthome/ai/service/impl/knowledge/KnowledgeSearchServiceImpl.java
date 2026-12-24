package com.smarthome.ai.service.impl.knowledge;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smarthome.ai.common.constant.KnowledgeConstants;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.config.KnowledgeProperties;
import com.smarthome.ai.dto.resp.knowledge.KnowledgeSearchResult;
import com.smarthome.ai.entity.knowledge.KnowledgeBase;
import com.smarthome.ai.entity.knowledge.KnowledgeChunk;
import com.smarthome.ai.entity.knowledge.KnowledgeDocument;
import com.smarthome.ai.mapper.knowledge.KnowledgeBaseMapper;
import com.smarthome.ai.mapper.knowledge.KnowledgeChunkMapper;
import com.smarthome.ai.mapper.knowledge.KnowledgeDocumentMapper;
import com.smarthome.ai.service.knowledge.KnowledgeSearchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class KnowledgeSearchServiceImpl implements KnowledgeSearchService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeSearchServiceImpl.class);
    private static final int MAX_TOP_K = 10;
    private static final int KB_STATUS_ENABLED = 1;
    private static final Pattern DAY_PATTERN = Pattern.compile("周[一二三四五六日天]");
    private static final List<String> MEALS = List.of("早餐", "午餐", "晚餐");

    private final VectorStore vectorStore;
    private final KnowledgeChunkMapper chunkMapper;
    private final KnowledgeDocumentMapper documentMapper;
    private final KnowledgeBaseMapper knowledgeBaseMapper;
    private final KnowledgeProperties properties;

    public KnowledgeSearchServiceImpl(VectorStore vectorStore,
                                      KnowledgeChunkMapper chunkMapper,
                                      KnowledgeDocumentMapper documentMapper,
                                      KnowledgeBaseMapper knowledgeBaseMapper,
                                      KnowledgeProperties properties) {
        this.vectorStore = vectorStore;
        this.chunkMapper = chunkMapper;
        this.documentMapper = documentMapper;
        this.knowledgeBaseMapper = knowledgeBaseMapper;
        this.properties = properties;
    }

    @Override
    public List<KnowledgeSearchResult> search(String query, Integer topK) {
        if (!StringUtils.hasText(query)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "查询内容不能为空");
        }
        int limit = topK == null || topK <= 0
                ? properties.getSearchTopK()
                : Math.min(topK, MAX_TOP_K);
        int recall = Math.min(Math.max(limit * 2, 10), 20);

        Map<Long, KnowledgeBase> bases = loadKnowledgeBases();
        Set<Long> enabledBaseIds = new HashSet<>();
        for (KnowledgeBase base : bases.values()) {
            if (base.getStatus() != null && base.getStatus() == KB_STATUS_ENABLED) {
                enabledBaseIds.add(base.getId());
            }
        }
        if (enabledBaseIds.isEmpty()) {
            return List.of();
        }

        List<String> queries = expandQueries(query);
        Map<String, RecallHit> merged = new LinkedHashMap<>();
        Exception lastError = null;

        for (String expanded : queries) {
            SearchRequest request = SearchRequest.builder()
                    .query(expanded)
                    .topK(recall)
                    .similarityThreshold(properties.getSimilarityThreshold())
                    .build();
            try {
                List<Document> documents = vectorStore.similaritySearch(request);
                if (documents == null) {
                    continue;
                }
                for (Document vectorDocument : documents) {
                    if (vectorDocument == null) {
                        continue;
                    }
                    Map<String, Object> metadata = vectorDocument.getMetadata();
                    Long chunkId = toLong(metadata == null ? null : metadata.get("chunkId"));
                    String key = chunkId != null
                            ? "c:" + chunkId
                            : "v:" + vectorDocument.getId();
                    double score = vectorDocument.getScore() == null ? 0.0 : vectorDocument.getScore();
                    RecallHit existing = merged.get(key);
                    if (existing == null || score > existing.score()) {
                        merged.put(key, new RecallHit(vectorDocument, score));
                    }
                }
            } catch (Exception e) {
                lastError = e;
                log.warn("知识库扩展检索失败: query={}, expanded={}, error={}",
                        query, expanded, e.getMessage());
            }
        }

        if (merged.isEmpty()) {
            if (lastError != null) {
                log.error("知识库检索失败: query={}", query, lastError);
                throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "知识库检索失败", lastError);
            }
            return List.of();
        }

        List<KnowledgeSearchResult> results = new ArrayList<>();
        Set<Long> seenChunks = new HashSet<>();
        for (RecallHit hit : merged.values()) {
            Document vectorDocument = hit.document();
            Map<String, Object> metadata = vectorDocument.getMetadata();
            Long chunkId = toLong(metadata == null ? null : metadata.get("chunkId"));
            KnowledgeChunk chunk = chunkId == null ? null : chunkMapper.selectById(chunkId);
            if (chunk == null) {
                chunk = chunkMapper.selectOne(new LambdaQueryWrapper<KnowledgeChunk>()
                        .eq(KnowledgeChunk::getVectorId, vectorDocument.getId()));
            }
            if (chunk == null || !seenChunks.add(chunk.getId())) {
                continue;
            }
            if (!KnowledgeConstants.DEFAULT_TENANT_ID.equals(chunk.getTenantId())) {
                continue;
            }
            KnowledgeBase base = bases.get(chunk.getKnowledgeBaseId());
            if (base == null || base.getStatus() == null || base.getStatus() != KB_STATUS_ENABLED) {
                continue;
            }
            // 兜底：即使 Worker 还没删掉向量，已删除/未就绪的文档也不能被检索到
            KnowledgeDocument document = documentMapper.selectById(chunk.getDocumentId());
            if (document == null || !KnowledgeConstants.STATUS_READY.equals(document.getStatus())) {
                continue;
            }
            double score = hit.score() + keywordBoost(query, chunk);
            results.add(new KnowledgeSearchResult(
                    chunk.getId(),
                    chunk.getDocumentId(),
                    document.getTitle(),
                    chunk.getContent(),
                    score,
                    chunk.getPageNo(),
                    chunk.getSection(),
                    base.getId(),
                    base.getName()));
        }

        String day = findDay(query);
        int finalLimit = limit;
        if (day != null && isMenuQuery(query)) {
            results.removeIf(result -> hasOtherDay(result.section(), day));
            addDayMenuChunks(results, seenChunks, day, bases, enabledBaseIds);
            finalLimit = Math.max(limit, 60);
        }

        results.sort(Comparator.comparing(KnowledgeSearchResult::score,
                Comparator.nullsLast(Comparator.reverseOrder())));
        if (results.size() > finalLimit) {
            return new ArrayList<>(results.subList(0, finalLimit));
        }
        return results;
    }

    private void addDayMenuChunks(List<KnowledgeSearchResult> results,
                                  Set<Long> seenChunks,
                                  String day,
                                  Map<Long, KnowledgeBase> bases,
                                  Set<Long> enabledBaseIds) {
        List<KnowledgeChunk> chunks = chunkMapper.selectList(new LambdaQueryWrapper<KnowledgeChunk>()
                .eq(KnowledgeChunk::getTenantId, KnowledgeConstants.DEFAULT_TENANT_ID)
                .in(KnowledgeChunk::getKnowledgeBaseId, enabledBaseIds)
                .like(KnowledgeChunk::getSection, day)
                .orderByAsc(KnowledgeChunk::getDocumentId)
                .orderByAsc(KnowledgeChunk::getChunkIndex)
                .last("LIMIT 60"));
        if (chunks == null || chunks.isEmpty()) {
            return;
        }
        Map<Long, KnowledgeDocument> documents = new LinkedHashMap<>();
        for (KnowledgeChunk chunk : chunks) {
            if (!seenChunks.add(chunk.getId())) {
                continue;
            }
            KnowledgeBase base = bases.get(chunk.getKnowledgeBaseId());
            if (base == null || base.getStatus() == null || base.getStatus() != KB_STATUS_ENABLED) {
                continue;
            }
            KnowledgeDocument document = documents.computeIfAbsent(chunk.getDocumentId(),
                    documentMapper::selectById);
            if (document == null || !KnowledgeConstants.STATUS_READY.equals(document.getStatus())) {
                continue;
            }
            results.add(new KnowledgeSearchResult(
                    chunk.getId(),
                    chunk.getDocumentId(),
                    document.getTitle(),
                    chunk.getContent(),
                    1.0,
                    chunk.getPageNo(),
                    chunk.getSection(),
                    base.getId(),
                    base.getName()));
        }
    }

    private Map<Long, KnowledgeBase> loadKnowledgeBases() {
        List<KnowledgeBase> bases = knowledgeBaseMapper.selectList(new LambdaQueryWrapper<KnowledgeBase>()
                .eq(KnowledgeBase::getTenantId, KnowledgeConstants.DEFAULT_TENANT_ID));
        Map<Long, KnowledgeBase> map = new HashMap<>();
        if (bases != null) {
            for (KnowledgeBase base : bases) {
                map.put(base.getId(), base);
            }
        }
        return map;
    }

    private List<String> expandQueries(String query) {
        List<String> queries = new ArrayList<>();
        queries.add(query.trim());
        String day = findDay(query);
        if (!isMenuQuery(query)) {
            return queries;
        }
        if (day != null) {
            queries.add(day + " 早餐 午餐 晚餐 完整菜单");
            queries.add(day + " 菜单 主题 价格");
        } else {
            queries.add(query + " 完整菜单 早餐 午餐 晚餐");
        }
        return queries;
    }

    private boolean isMenuQuery(String query) {
        return query.contains("吃")
                || query.contains("菜单")
                || query.contains("自助")
                || query.contains("早餐")
                || query.contains("午餐")
                || query.contains("晚餐")
                || query.contains("餐厅");
    }

    private String findDay(String query) {
        Matcher matcher = DAY_PATTERN.matcher(query);
        return matcher.find() ? matcher.group() : null;
    }

    private boolean hasOtherDay(String section, String day) {
        if (!StringUtils.hasText(section)) {
            return false;
        }
        Matcher matcher = DAY_PATTERN.matcher(section);
        while (matcher.find()) {
            if (!matcher.group().equals(day)) {
                return true;
            }
        }
        return false;
    }

    private double keywordBoost(String query, KnowledgeChunk chunk) {
        String section = chunk.getSection() == null ? "" : chunk.getSection();
        String content = chunk.getContent() == null ? "" : chunk.getContent();
        String haystack = section + "\n" + content;
        double boost = 0.0;
        String day = findDay(query);
        if (StringUtils.hasText(day) && haystack.contains(day)) {
            boost += 0.10;
        }
        for (String meal : MEALS) {
            if (query.contains(meal) && haystack.contains(meal)) {
                boost += 0.05;
            }
        }
        if (query.contains("菜单") && haystack.contains("菜单")) {
            boost += 0.03;
        }
        return boost;
    }

    private record RecallHit(Document document, double score) {
    }

    private Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }

}
