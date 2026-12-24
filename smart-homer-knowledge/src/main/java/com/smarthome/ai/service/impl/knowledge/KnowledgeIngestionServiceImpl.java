package com.smarthome.ai.service.impl.knowledge;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.common.constant.KnowledgeConstants;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.entity.knowledge.KnowledgeChunk;
import com.smarthome.ai.entity.knowledge.KnowledgeDocument;
import com.smarthome.ai.mapper.knowledge.KnowledgeChunkMapper;
import com.smarthome.ai.mapper.knowledge.KnowledgeDocumentMapper;
import com.smarthome.ai.service.knowledge.KnowledgeChunker;
import com.smarthome.ai.service.knowledge.KnowledgeIngestionService;
import com.smarthome.ai.service.knowledge.KnowledgeStorageService;
import com.smarthome.ai.service.knowledge.KnowledgeTextExtractor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class KnowledgeIngestionServiceImpl implements KnowledgeIngestionService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeIngestionServiceImpl.class);
    private static final int EMBEDDING_BATCH_SIZE = 10;

    private final KnowledgeDocumentMapper documentMapper;
    private final KnowledgeChunkMapper chunkMapper;
    private final KnowledgeStorageService storageService;
    private final KnowledgeTextExtractor textExtractor;
    private final KnowledgeChunker chunker;
    private final VectorStore vectorStore;
    private final ObjectMapper objectMapper;

    public KnowledgeIngestionServiceImpl(KnowledgeDocumentMapper documentMapper,
                                         KnowledgeChunkMapper chunkMapper,
                                         KnowledgeStorageService storageService,
                                         KnowledgeTextExtractor textExtractor,
                                         KnowledgeChunker chunker,
                                         VectorStore vectorStore,
                                         ObjectMapper objectMapper) {
        this.documentMapper = documentMapper;
        this.chunkMapper = chunkMapper;
        this.storageService = storageService;
        this.textExtractor = textExtractor;
        this.chunker = chunker;
        this.vectorStore = vectorStore;
        this.objectMapper = objectMapper;
    }

    @Override
    public void ingest(Long documentId) {
        KnowledgeDocument document = documentMapper.selectById(documentId);
        if (document == null) {
            log.warn("知识文档不存在，跳过索引: id={}", documentId);
            return;
        }
        if (KnowledgeConstants.STATUS_DELETED.equals(document.getStatus())) {
            // 删除任务可能先执行完，这里再兜底清一次残留
            log.info("知识文档已删除，清理残留后跳过索引: id={}", documentId);
            removeIndex(documentId);
            return;
        }

        markProcessing(documentId);
        try {
            // 重试/重建时先清掉旧内容，保证重复执行不会产生重复向量
            removeIndex(documentId);

            Path file = storageService.resolve(document.getStoragePath());
            String text = textExtractor.extract(file, document.getFileName());
            List<KnowledgeChunker.ChunkDraft> chunks = chunker.chunk(text);
            if (chunks.isEmpty()) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "文档没有可索引的文本");
            }

            List<Document> batch = new ArrayList<>();
            int chunkIndex = 0;
            for (KnowledgeChunker.ChunkDraft draft : chunks) {
                String content = draft.content();
                KnowledgeChunk chunk = new KnowledgeChunk();
                chunk.setDocumentId(document.getId());
                chunk.setKnowledgeBaseId(document.getKnowledgeBaseId());
                chunk.setTenantId(document.getTenantId());
                chunk.setChunkIndex(chunkIndex);
                chunk.setContent(content);
                chunk.setCharCount(content.length());
                chunk.setTokenCount(content.length());
                chunk.setSection(draft.sectionPath());
                chunk.setMetadata(buildChunkMetadata(document, chunkIndex, draft));
                String vectorId = KnowledgeConstants.VECTOR_ID_PREFIX + UUID.randomUUID();
                chunk.setVectorId(vectorId);
                chunk.setEmbeddingVersion(document.getEmbeddingVersion());
                chunkMapper.insert(chunk);

                batch.add(Document.builder()
                        .id(vectorId)
                        .text(buildEmbeddingText(draft))
                        .metadata(buildVectorMetadata(document, chunk, draft))
                        .build());
                chunkIndex++;

                if (batch.size() >= EMBEDDING_BATCH_SIZE) {
                    vectorStore.add(batch);
                    batch.clear();
                }
            }
            if (!batch.isEmpty()) {
                vectorStore.add(batch);
            }

            markReady(documentId, chunks.size());
        } catch (Exception e) {
            markFailed(documentId, e);
            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "知识文档索引失败: " + message, e);
        }
    }

    @Override
    public void purge(Long documentId) {
        // 先删向量再删 MySQL 记录：中途失败时 chunk 还在，重试还能拿到 vectorId
        removeIndex(documentId);
        KnowledgeDocument document = documentMapper.selectById(documentId);
        if (document != null && StringUtils.hasText(document.getStoragePath())) {
            storageService.delete(document.getStoragePath());
        }
        log.info("知识文档数据已清理: id={}", documentId);
    }

    private void removeIndex(Long documentId) {
        List<KnowledgeChunk> existing = chunkMapper.selectList(
                new LambdaQueryWrapper<KnowledgeChunk>().eq(KnowledgeChunk::getDocumentId, documentId));
        if (existing == null || existing.isEmpty()) {
            return;
        }
        List<String> vectorIds = existing.stream()
                .map(KnowledgeChunk::getVectorId)
                .filter(StringUtils::hasText)
                .toList();
        if (!vectorIds.isEmpty()) {
            vectorStore.delete(vectorIds);
        }
        chunkMapper.delete(new LambdaQueryWrapper<KnowledgeChunk>()
                .eq(KnowledgeChunk::getDocumentId, documentId));
    }

    private void markProcessing(Long documentId) {
        documentMapper.update(null, new LambdaUpdateWrapper<KnowledgeDocument>()
                .eq(KnowledgeDocument::getId, documentId)
                .ne(KnowledgeDocument::getStatus, KnowledgeConstants.STATUS_DELETED)
                .set(KnowledgeDocument::getStatus, KnowledgeConstants.STATUS_PROCESSING)
                .set(KnowledgeDocument::getErrorMessage, null)
                .set(KnowledgeDocument::getProcessingStartedAt, LocalDateTime.now())
                .set(KnowledgeDocument::getUpdatedAt, LocalDateTime.now()));
    }

    private void markReady(Long documentId, int chunkCount) {
        int rows = documentMapper.update(null, new LambdaUpdateWrapper<KnowledgeDocument>()
                .eq(KnowledgeDocument::getId, documentId)
                .eq(KnowledgeDocument::getStatus, KnowledgeConstants.STATUS_PROCESSING)
                .set(KnowledgeDocument::getStatus, KnowledgeConstants.STATUS_READY)
                .set(KnowledgeDocument::getChunkCount, chunkCount)
                .set(KnowledgeDocument::getErrorMessage, null)
                .set(KnowledgeDocument::getProcessingFinishedAt, LocalDateTime.now())
                .set(KnowledgeDocument::getUpdatedAt, LocalDateTime.now()));
        if (rows == 0) {
            // 处理期间文档被删除：刚写入的 chunk/向量作废，立刻清理
            log.warn("索引完成时文档状态已变化，清理本次写入: id={}", documentId);
            removeIndex(documentId);
            return;
        }
        log.info("知识文档索引完成: id={}, chunks={}", documentId, chunkCount);
    }

    private void markFailed(Long documentId, Exception e) {
        String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        if (message.length() > 1000) {
            message = message.substring(0, 1000);
        }
        documentMapper.update(null, new LambdaUpdateWrapper<KnowledgeDocument>()
                .eq(KnowledgeDocument::getId, documentId)
                .ne(KnowledgeDocument::getStatus, KnowledgeConstants.STATUS_DELETED)
                .set(KnowledgeDocument::getStatus, KnowledgeConstants.STATUS_FAILED)
                .set(KnowledgeDocument::getErrorMessage, message)
                .set(KnowledgeDocument::getProcessingFinishedAt, LocalDateTime.now())
                .set(KnowledgeDocument::getUpdatedAt, LocalDateTime.now())
                .setSql("retry_count = retry_count + 1"));
    }

    private String buildChunkMetadata(KnowledgeDocument document, int chunkIndex,
                                      KnowledgeChunker.ChunkDraft draft) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("source", document.getFileName());
        metadata.put("title", document.getTitle());
        metadata.put("chunkIndex", chunkIndex);
        metadata.put("section", draft.sectionPath());
        metadata.put("dayOfWeek", draft.dayOfWeek());
        metadata.put("meal", draft.meal());
        metadata.put("category", draft.category());
        try {
            return objectMapper.writeValueAsString(metadata);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    private Map<String, Object> buildVectorMetadata(KnowledgeDocument document, KnowledgeChunk chunk,
                                                    KnowledgeChunker.ChunkDraft draft) {
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("chunkId", chunk.getId());
        metadata.put("documentId", document.getId());
        metadata.put("knowledgeBaseId", document.getKnowledgeBaseId());
        metadata.put("tenantId", document.getTenantId());
        metadata.put("title", document.getTitle());
        metadata.put("docType", document.getDocType() == null ? "" : document.getDocType());
        if (StringUtils.hasText(draft.sectionPath())) {
            metadata.put("section", draft.sectionPath());
        }
        if (StringUtils.hasText(draft.dayOfWeek())) {
            metadata.put("dayOfWeek", draft.dayOfWeek());
        }
        if (StringUtils.hasText(draft.meal())) {
            metadata.put("meal", draft.meal());
        }
        if (StringUtils.hasText(draft.category())) {
            metadata.put("category", draft.category());
        }
        return metadata;
    }

    private String buildEmbeddingText(KnowledgeChunker.ChunkDraft draft) {
        if (!StringUtils.hasText(draft.sectionPath())) {
            return draft.content();
        }
        return "[章节] " + draft.sectionPath() + "\n[内容]\n" + draft.content();
    }
}
