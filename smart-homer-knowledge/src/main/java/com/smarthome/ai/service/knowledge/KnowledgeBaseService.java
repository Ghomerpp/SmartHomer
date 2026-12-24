package com.smarthome.ai.service.knowledge;

import com.smarthome.ai.dto.req.knowledge.KnowledgeBaseCreateRequest;
import com.smarthome.ai.dto.req.knowledge.KnowledgeBaseUpdateRequest;
import com.smarthome.ai.dto.resp.knowledge.KnowledgeBaseView;

import java.util.List;

public interface KnowledgeBaseService {

    List<KnowledgeBaseView> list();

    KnowledgeBaseView create(KnowledgeBaseCreateRequest request);

    KnowledgeBaseView update(Long id, KnowledgeBaseUpdateRequest request);

    void delete(Long id);
}
