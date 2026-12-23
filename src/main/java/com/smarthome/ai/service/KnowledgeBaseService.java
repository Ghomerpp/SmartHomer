package com.smarthome.ai.service;

import com.smarthome.ai.dto.req.KnowledgeBaseCreateRequest;
import com.smarthome.ai.dto.req.KnowledgeBaseUpdateRequest;
import com.smarthome.ai.dto.resp.KnowledgeBaseView;

import java.util.List;

public interface KnowledgeBaseService {

    List<KnowledgeBaseView> list();

    KnowledgeBaseView create(KnowledgeBaseCreateRequest request);

    KnowledgeBaseView update(Long id, KnowledgeBaseUpdateRequest request);

    void delete(Long id);
}
