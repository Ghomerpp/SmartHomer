package com.smarthome.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smarthome.ai.common.constant.KnowledgeConstants;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.config.KnowledgeProperties;
import com.smarthome.ai.dto.resp.KnowledgeSearchResult;
import com.smarthome.ai.entity.KnowledgeChunk;
import com.smarthome.ai.entity.KnowledgeDocument;
import com.smarthome.ai.mapper.KnowledgeChunkMapper;
import com.smarthome.ai.mapper.KnowledgeDocumentMapper;
import com.smarthome.ai.service.KnowledgeSearchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class KnowledgeSearchServiceImpl implements KnowledgeSearchService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeSearchServiceImpl.class);
    private static final int MAX_TOP_K = 10;

    private final VectorStore vectorStore;
    private final KnowledgeChunkMapper chunkMapper;
    private final KnowledgeDocumentMapper documentMapper;
    private final KnowledgeProperties properties;

    public KnowledgeSearchServiceImpl(VectorStore vectorStore,
                                      KnowledgeChunkMapper chunkMapper,
                                      KnowledgeDocumentMapper documentMapper,
                                      KnowledgeProperties properties) {
        this.vectorStore = vectorStore;
        this.chunkMapper = chunkMapper;
        this.documentMapper = documentMapper;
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

        SearchRequest request = SearchRequest.builder()
                .query(query)
                .topK(limit)
                .similarityThreshold(properties.getSimilarityThreshold())
                .build();

        List<Document> documents;
        try {
            documents = vectorStore.similaritySearch(request);
        } catch (Exception e) {
            log.error("知识库检索失败: query={}", query, e);
            throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "知识库检索失败", e);
        }
        if (documents == null || documents.isEmpty()) {
            return List.of();
        }

        List<KnowledgeSearchResult> results = new ArrayList<>();
        for (Document vectorDocument : documents) {
            Map<String, Object> metadata = vectorDocument.getMetadata();
            KnowledgeChunk chunk = null;
            Long chunkId = toLong(metadata.get("chunkId"));
            if (chunkId != null) {
                chunk = chunkMapper.selectById(chunkId);
            }
            if (chunk == null) {
                chunk = chunkMapper.selectOne(new LambdaQueryWrapper<KnowledgeChunk>()
                        .eq(KnowledgeChunk::getVectorId, vectorDocument.getId()));
            }
            if (chunk == null) {
                continue;
            }
            if (!KnowledgeConstants.DEFAULT_TENANT_ID.equals(chunk.getTenantId())) {
                continue;
            }
            // 兜底：即使 Worker 还没删掉向量，已删除/未就绪的文档也不能被检索到
            KnowledgeDocument document = documentMapper.selectById(chunk.getDocumentId());
            if (document == null || !KnowledgeConstants.STATUS_READY.equals(document.getStatus())) {
                continue;
            }
            results.add(new KnowledgeSearchResult(
                    chunk.getId(),
                    chunk.getDocumentId(),
                    document.getTitle(),
                    chunk.getContent(),
                    vectorDocument.getScore(),
                    chunk.getPageNo(),
                    chunk.getSection()));
        }
        return results;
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
