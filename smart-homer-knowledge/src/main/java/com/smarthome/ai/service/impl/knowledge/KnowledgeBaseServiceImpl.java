package com.smarthome.ai.service.impl.knowledge;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.smarthome.ai.common.constant.KnowledgeConstants;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.dto.req.knowledge.KnowledgeBaseCreateRequest;
import com.smarthome.ai.dto.req.knowledge.KnowledgeBaseUpdateRequest;
import com.smarthome.ai.dto.resp.knowledge.KnowledgeBaseView;
import com.smarthome.ai.entity.knowledge.KnowledgeBase;
import com.smarthome.ai.entity.knowledge.KnowledgeDocument;
import com.smarthome.ai.mapper.knowledge.KnowledgeBaseMapper;
import com.smarthome.ai.mapper.knowledge.KnowledgeDocumentMapper;
import com.smarthome.ai.service.knowledge.KnowledgeBaseService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class KnowledgeBaseServiceImpl implements KnowledgeBaseService {

    private static final int STATUS_ENABLED = 1;
    private static final int STATUS_DISABLED = 0;
    private static final int NAME_MAX_LENGTH = 64;
    private static final int DESCRIPTION_MAX_LENGTH = 512;

    private final KnowledgeBaseMapper knowledgeBaseMapper;
    private final KnowledgeDocumentMapper documentMapper;

    public KnowledgeBaseServiceImpl(KnowledgeBaseMapper knowledgeBaseMapper,
                                    KnowledgeDocumentMapper documentMapper) {
        this.knowledgeBaseMapper = knowledgeBaseMapper;
        this.documentMapper = documentMapper;
    }

    @Override
    public List<KnowledgeBaseView> list() {
        List<KnowledgeBase> bases = knowledgeBaseMapper.selectList(new LambdaQueryWrapper<KnowledgeBase>()
                .eq(KnowledgeBase::getTenantId, KnowledgeConstants.DEFAULT_TENANT_ID)
                .orderByAsc(KnowledgeBase::getId));
        return bases.stream().map(this::toView).toList();
    }

    @Override
    @Transactional
    public KnowledgeBaseView create(KnowledgeBaseCreateRequest request) {
        if (request == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "请求参数不能为空");
        }
        String name = normalizeName(request.name());
        ensureNameAvailable(name, null);
        String description = normalizeDescription(request.description());

        KnowledgeBase base = new KnowledgeBase();
        base.setTenantId(KnowledgeConstants.DEFAULT_TENANT_ID);
        base.setOwnerUserId(KnowledgeConstants.LOCAL_USER_ID);
        base.setName(name);
        base.setPersona(KnowledgeConstants.DEFAULT_PERSONA);
        base.setDescription(description);
        base.setVisibility("PRIVATE");
        base.setEmbeddingModel(KnowledgeConstants.EMBEDDING_MODEL);
        base.setEmbeddingVersion(KnowledgeConstants.EMBEDDING_VERSION);
        base.setStatus(STATUS_ENABLED);
        knowledgeBaseMapper.insert(base);
        return toView(knowledgeBaseMapper.selectById(base.getId()));
    }

    @Override
    @Transactional
    public KnowledgeBaseView update(Long id, KnowledgeBaseUpdateRequest request) {
        KnowledgeBase existing = requireBase(id);
        if (request == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "请求参数不能为空");
        }
        LambdaUpdateWrapper<KnowledgeBase> update = new LambdaUpdateWrapper<KnowledgeBase>()
                .eq(KnowledgeBase::getId, existing.getId());
        boolean changed = false;

        if (request.name() != null) {
            String name = normalizeName(request.name());
            ensureNameAvailable(name, existing.getId());
            update.set(KnowledgeBase::getName, name);
            changed = true;
        }
        if (request.description() != null) {
            update.set(KnowledgeBase::getDescription, normalizeDescription(request.description()));
            changed = true;
        }
        if (request.status() != null) {
            if (request.status() != STATUS_ENABLED && request.status() != STATUS_DISABLED) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "知识库状态不合法");
            }
            update.set(KnowledgeBase::getStatus, request.status());
            changed = true;
        }
        if (changed) {
            update.set(KnowledgeBase::getUpdatedAt, LocalDateTime.now());
            knowledgeBaseMapper.update(null, update);
        }
        return toView(knowledgeBaseMapper.selectById(existing.getId()));
    }

    @Override
    @Transactional
    public void delete(Long id) {
        KnowledgeBase existing = requireBase(id);
        Long docCount = documentMapper.selectCount(new LambdaQueryWrapper<KnowledgeDocument>()
                .eq(KnowledgeDocument::getKnowledgeBaseId, existing.getId()));
        if (docCount != null && docCount > 0) {
            throw new BusinessException(ResultCode.PARAM_ERROR,
                    "该知识库下还有文档记录，请先清理文档后再删除知识库");
        }
        knowledgeBaseMapper.deleteById(existing.getId());
    }

    private KnowledgeBase requireBase(Long id) {
        KnowledgeBase base = id == null ? null : knowledgeBaseMapper.selectById(id);
        if (base == null || !KnowledgeConstants.DEFAULT_TENANT_ID.equals(base.getTenantId())) {
            throw new BusinessException(ResultCode.NOT_FOUND, "知识库不存在");
        }
        return base;
    }

    private String normalizeName(String value) {
        if (!StringUtils.hasText(value)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "知识库名称不能为空");
        }
        String name = value.trim();
        if (name.length() > NAME_MAX_LENGTH) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "知识库名称不能超过64个字符");
        }
        return name;
    }

    private String normalizeDescription(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        String description = value.trim();
        if (description.length() > DESCRIPTION_MAX_LENGTH) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "知识库说明不能超过512个字符");
        }
        return description;
    }

    private void ensureNameAvailable(String name, Long excludeId) {
        LambdaQueryWrapper<KnowledgeBase> wrapper = new LambdaQueryWrapper<KnowledgeBase>()
                .eq(KnowledgeBase::getTenantId, KnowledgeConstants.DEFAULT_TENANT_ID)
                .eq(KnowledgeBase::getName, name);
        if (excludeId != null) {
            wrapper.ne(KnowledgeBase::getId, excludeId);
        }
        Long count = knowledgeBaseMapper.selectCount(wrapper);
        if (count != null && count > 0) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "知识库名称已存在");
        }
    }

    private KnowledgeBaseView toView(KnowledgeBase base) {
        Long documentCount = documentMapper.selectCount(new LambdaQueryWrapper<KnowledgeDocument>()
                .eq(KnowledgeDocument::getKnowledgeBaseId, base.getId())
                .ne(KnowledgeDocument::getStatus, KnowledgeConstants.STATUS_DELETED));
        return new KnowledgeBaseView(
                base.getId(),
                base.getName(),
                base.getDescription(),
                base.getStatus(),
                base.getEmbeddingModel(),
                base.getEmbeddingVersion(),
                documentCount == null ? 0L : documentCount,
                base.getCreatedAt(),
                base.getUpdatedAt());
    }
}
