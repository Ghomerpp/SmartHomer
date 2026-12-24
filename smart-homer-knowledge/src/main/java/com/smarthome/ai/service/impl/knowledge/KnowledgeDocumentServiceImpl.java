package com.smarthome.ai.service.impl.knowledge;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.smarthome.ai.common.constant.KnowledgeConstants;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.config.KnowledgeProperties;
import com.smarthome.ai.dto.resp.knowledge.KnowledgeChunkPreviewView;
import com.smarthome.ai.dto.resp.knowledge.KnowledgeDocumentPreviewView;
import com.smarthome.ai.dto.resp.knowledge.KnowledgeDocumentView;
import com.smarthome.ai.dto.resp.knowledge.KnowledgeUploadResult;
import com.smarthome.ai.entity.knowledge.KnowledgeBase;
import com.smarthome.ai.entity.knowledge.KnowledgeChunk;
import com.smarthome.ai.entity.knowledge.KnowledgeDocument;
import com.smarthome.ai.mapper.knowledge.KnowledgeBaseMapper;
import com.smarthome.ai.mapper.knowledge.KnowledgeChunkMapper;
import com.smarthome.ai.mapper.knowledge.KnowledgeDocumentMapper;
import com.smarthome.ai.service.knowledge.KnowledgeDocumentService;
import com.smarthome.ai.service.knowledge.KnowledgeStorageService;
import com.smarthome.ai.service.knowledge.KnowledgeTaskService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class KnowledgeDocumentServiceImpl implements KnowledgeDocumentService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeDocumentServiceImpl.class);

    private final KnowledgeDocumentMapper documentMapper;
    private final KnowledgeBaseMapper knowledgeBaseMapper;
    private final KnowledgeChunkMapper chunkMapper;
    private final KnowledgeStorageService storageService;
    private final KnowledgeTaskService taskService;
    private final KnowledgeProperties properties;

    public KnowledgeDocumentServiceImpl(KnowledgeDocumentMapper documentMapper,
                                        KnowledgeBaseMapper knowledgeBaseMapper,
                                        KnowledgeChunkMapper chunkMapper,
                                        KnowledgeStorageService storageService,
                                        KnowledgeTaskService taskService,
                                        KnowledgeProperties properties) {
        this.documentMapper = documentMapper;
        this.knowledgeBaseMapper = knowledgeBaseMapper;
        this.chunkMapper = chunkMapper;
        this.storageService = storageService;
        this.taskService = taskService;
        this.properties = properties;
    }

    /**
     * 文件先落盘，再在同一个 MySQL 事务里写 document 和 task。
     * 事务提交前 Worker 看不到任务，避免“任务已执行但文档还没提交”。
     */
    @Override
    @Transactional
    public KnowledgeUploadResult upload(MultipartFile file, String title, String docType, Long knowledgeBaseId) {
        validateFile(file);
        KnowledgeBase knowledgeBase = resolveKnowledgeBase(knowledgeBaseId);

        KnowledgeStorageService.StoredFile stored = storageService.save(file, knowledgeBase.getTenantId());
        try {
            KnowledgeDocument duplicate = documentMapper.selectOne(new LambdaQueryWrapper<KnowledgeDocument>()
                    .eq(KnowledgeDocument::getKnowledgeBaseId, knowledgeBase.getId())
                    .eq(KnowledgeDocument::getFileHash, stored.fileHash()));
            if (duplicate != null) {
                return handleDuplicate(duplicate, file, stored);
            }

            KnowledgeDocument document = new KnowledgeDocument();
            document.setKnowledgeBaseId(knowledgeBase.getId());
            document.setTenantId(knowledgeBase.getTenantId());
            document.setOwnerUserId(KnowledgeConstants.LOCAL_USER_ID);
            document.setTitle(buildTitle(title, file.getOriginalFilename()));
            document.setFileName(file.getOriginalFilename());
            document.setStorageType(KnowledgeConstants.STORAGE_TYPE_LOCAL);
            document.setStoragePath(stored.storagePath());
            document.setMimeType(file.getContentType());
            document.setFileSize(stored.size());
            document.setFileHash(stored.fileHash());
            document.setPageCount(0);
            document.setChunkCount(0);
            document.setStatus(KnowledgeConstants.STATUS_UPLOADED);
            document.setRetryCount(0);
            document.setEmbeddingModel(KnowledgeConstants.EMBEDDING_MODEL);
            document.setEmbeddingVersion(KnowledgeConstants.EMBEDDING_VERSION);
            document.setSourceType(KnowledgeConstants.SOURCE_TYPE_UPLOAD);
            document.setDocType(StringUtils.hasText(docType) ? docType : "MANUAL");
            documentMapper.insert(document);

            taskService.enqueueIngest(document);
            log.info("知识文档已入库，等待 Worker 索引: id={}, fileName={}",
                    document.getId(), file.getOriginalFilename());
            return toUploadResult(document);
        } catch (RuntimeException e) {
            storageService.delete(stored.storagePath());
            throw e;
        }
    }

    @Override
    public List<KnowledgeDocumentView> list(Long knowledgeBaseId) {
        List<KnowledgeDocument> documents = documentMapper.selectList(
                new LambdaQueryWrapper<KnowledgeDocument>()
                        .eq(KnowledgeDocument::getTenantId, KnowledgeConstants.DEFAULT_TENANT_ID)
                        .ne(KnowledgeDocument::getStatus, KnowledgeConstants.STATUS_DELETED)
                        .eq(knowledgeBaseId != null, KnowledgeDocument::getKnowledgeBaseId, knowledgeBaseId)
                        .orderByDesc(KnowledgeDocument::getId));
        return documents.stream().map(this::toView).toList();
    }

    @Override
    public KnowledgeDocumentView get(Long id) {
        KnowledgeDocument document = documentMapper.selectById(id);
        if (document == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "知识文档不存在");
        }
        return toView(document);
    }

    @Override
    public KnowledgeDocumentPreviewView preview(Long id) {
        KnowledgeDocument document = documentMapper.selectById(id);
        if (document == null || KnowledgeConstants.STATUS_DELETED.equals(document.getStatus())) {
            throw new BusinessException(ResultCode.NOT_FOUND, "知识文档不存在或已删除");
        }
        List<KnowledgeChunk> chunks = chunkMapper.selectList(new LambdaQueryWrapper<KnowledgeChunk>()
                .eq(KnowledgeChunk::getDocumentId, id)
                .orderByAsc(KnowledgeChunk::getChunkIndex));
        List<KnowledgeChunkPreviewView> views = chunks == null ? List.of() : chunks.stream()
                .map(chunk -> new KnowledgeChunkPreviewView(
                        chunk.getId(),
                        chunk.getChunkIndex(),
                        chunk.getContent(),
                        chunk.getCharCount(),
                        chunk.getPageNo(),
                        chunk.getSection()))
                .toList();
        return new KnowledgeDocumentPreviewView(
                document.getId(), document.getTitle(), document.getFileName(),
                document.getDocType(), document.getStatus(), document.getChunkCount(),
                document.getErrorMessage(), document.getCreatedAt(),
                document.getProcessingFinishedAt(), views);
    }

    @Override
    @Transactional
    public void delete(Long id) {
        KnowledgeDocument document = documentMapper.selectById(id);
        if (document == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "知识文档不存在");
        }
        if (KnowledgeConstants.STATUS_DELETED.equals(document.getStatus())) {
            return;
        }
        // 条件更新：只有真正把状态从“非 DELETED”改成“DELETED”的那一次 affectedRows 才是 1，
        // 并发重复删除时只有一个请求能继续入队。
        int updated = documentMapper.update(null, new LambdaUpdateWrapper<KnowledgeDocument>()
                .eq(KnowledgeDocument::getId, id)
                .ne(KnowledgeDocument::getStatus, KnowledgeConstants.STATUS_DELETED)
                .set(KnowledgeDocument::getStatus, KnowledgeConstants.STATUS_DELETED)
                .set(KnowledgeDocument::getUpdatedAt, LocalDateTime.now()));
        if (updated == 0) {
            return;
        }
        taskService.cancelPendingIndexing(id);
        taskService.enqueueDelete(document);
        log.info("知识文档已标记删除，等待 Worker 清理向量和文件: id={}", id);
    }

    @Override
    @Transactional
    public KnowledgeDocumentView reindex(Long id) {
        KnowledgeDocument document = documentMapper.selectById(id);
        if (document == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "知识文档不存在");
        }
        if (KnowledgeConstants.STATUS_DELETED.equals(document.getStatus())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "已删除的文档不能重建索引");
        }
        documentMapper.update(null, new LambdaUpdateWrapper<KnowledgeDocument>()
                .eq(KnowledgeDocument::getId, id)
                .set(KnowledgeDocument::getStatus, KnowledgeConstants.STATUS_UPLOADED)
                .set(KnowledgeDocument::getErrorMessage, null)
                .set(KnowledgeDocument::getRetryCount, 0)
                .set(KnowledgeDocument::getUpdatedAt, LocalDateTime.now()));
        taskService.enqueueReindex(document);
        log.info("知识文档已提交重建索引: id={}", id);
        return toView(documentMapper.selectById(id));
    }

    private KnowledgeUploadResult handleDuplicate(KnowledgeDocument duplicate,
                                                  MultipartFile file,
                                                  KnowledgeStorageService.StoredFile stored) {
        String status = duplicate.getStatus();
        if (KnowledgeConstants.STATUS_READY.equals(status)
                || KnowledgeConstants.STATUS_PROCESSING.equals(status)) {
            storageService.delete(stored.storagePath());
            log.info("重复上传，复用已有文档: id={}, status={}", duplicate.getId(), status);
            return toUploadResult(duplicate);
        }

        if (KnowledgeConstants.STATUS_UPLOADED.equals(status)) {
            // 内容相同、文件已存在，可能只是之前的任务丢了，删掉新副本重新入队
            storageService.delete(stored.storagePath());
            taskService.enqueueIngest(duplicate);
            log.info("文档已存在但尚未完成索引，重新入队: id={}", duplicate.getId());
            return toUploadResult(duplicate);
        }

        // FAILED / DELETED：用新文件覆盖并重新走索引
        String oldPath = duplicate.getStoragePath();
        documentMapper.update(null, new LambdaUpdateWrapper<KnowledgeDocument>()
                .eq(KnowledgeDocument::getId, duplicate.getId())
                .set(KnowledgeDocument::getStoragePath, stored.storagePath())
                .set(KnowledgeDocument::getFileName, file.getOriginalFilename())
                .set(KnowledgeDocument::getMimeType, file.getContentType())
                .set(KnowledgeDocument::getFileSize, stored.size())
                .set(KnowledgeDocument::getStatus, KnowledgeConstants.STATUS_UPLOADED)
                .set(KnowledgeDocument::getErrorMessage, null)
                .set(KnowledgeDocument::getRetryCount, 0)
                .set(KnowledgeDocument::getChunkCount, 0)
                .set(KnowledgeDocument::getProcessingFinishedAt, null)
                .set(KnowledgeDocument::getUpdatedAt, LocalDateTime.now()));
        if (StringUtils.hasText(oldPath) && !oldPath.equals(stored.storagePath())) {
            storageService.delete(oldPath);
        }
        KnowledgeDocument refreshed = documentMapper.selectById(duplicate.getId());
        taskService.enqueueIngest(refreshed);
        log.info("重复上传的文档已重新激活: id={}, previousStatus={}", refreshed.getId(), status);
        return toUploadResult(refreshed);
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "请选择要上传的文件");
        }
        long maxBytes = properties.getMaxFileSizeMb() * 1024 * 1024;
        if (file.getSize() > maxBytes) {
            throw new BusinessException(ResultCode.PARAM_ERROR,
                    "文件不能超过 " + properties.getMaxFileSizeMb() + "MB");
        }
        String extension = extension(file.getOriginalFilename());
        if (!KnowledgeConstants.ALLOWED_EXTENSIONS.contains(extension)) {
            throw new BusinessException(ResultCode.PARAM_ERROR,
                    "不支持的文件类型，仅支持 pdf/doc/docx/md/txt");
        }
    }

    private KnowledgeBase resolveKnowledgeBase(Long knowledgeBaseId) {
        if (knowledgeBaseId != null) {
            KnowledgeBase knowledgeBase = knowledgeBaseMapper.selectById(knowledgeBaseId);
            if (knowledgeBase == null
                    || !KnowledgeConstants.DEFAULT_TENANT_ID.equals(knowledgeBase.getTenantId())) {
                throw new BusinessException(ResultCode.NOT_FOUND, "知识库不存在");
            }
            return knowledgeBase;
        }

        KnowledgeBase defaultBase = knowledgeBaseMapper.selectOne(new LambdaQueryWrapper<KnowledgeBase>()
                .eq(KnowledgeBase::getTenantId, KnowledgeConstants.DEFAULT_TENANT_ID)
                .eq(KnowledgeBase::getName, KnowledgeConstants.DEFAULT_KB_NAME));
        if (defaultBase != null) {
            return defaultBase;
        }

        KnowledgeBase created = new KnowledgeBase();
        created.setTenantId(KnowledgeConstants.DEFAULT_TENANT_ID);
        created.setOwnerUserId(KnowledgeConstants.LOCAL_USER_ID);
        created.setName(KnowledgeConstants.DEFAULT_KB_NAME);
        created.setPersona(KnowledgeConstants.DEFAULT_PERSONA);
        created.setDescription("本地上传的知识文档");
        created.setVisibility("PRIVATE");
        created.setEmbeddingModel(KnowledgeConstants.EMBEDDING_MODEL);
        created.setEmbeddingVersion(KnowledgeConstants.EMBEDDING_VERSION);
        created.setStatus(1);
        knowledgeBaseMapper.insert(created);
        return created;
    }

    private String buildTitle(String title, String fileName) {
        String value = StringUtils.hasText(title) ? title : stripExtension(fileName);
        if (!StringUtils.hasText(value)) {
            value = "未命名文档";
        }
        return value.length() > 255 ? value.substring(0, 255) : value;
    }

    private String stripExtension(String fileName) {
        if (!StringUtils.hasText(fileName)) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    private String extension(String fileName) {
        if (!StringUtils.hasText(fileName)) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return dot >= 0 ? fileName.substring(dot + 1).toLowerCase() : "";
    }

    private KnowledgeUploadResult toUploadResult(KnowledgeDocument document) {
        return new KnowledgeUploadResult(document.getId(), document.getTitle(),
                document.getFileName(), document.getStatus(), document.getChunkCount());
    }

    private KnowledgeDocumentView toView(KnowledgeDocument document) {
        return new KnowledgeDocumentView(document.getId(), document.getKnowledgeBaseId(),
                document.getTitle(), document.getFileName(),
                document.getDocType(), document.getStatus(), document.getChunkCount(),
                document.getErrorMessage(), document.getCreatedAt(), document.getProcessingFinishedAt());
    }
}
