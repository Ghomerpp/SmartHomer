package com.smarthome.ai.service.knowledge;

import com.smarthome.ai.dto.resp.knowledge.KnowledgeSearchResult;

import java.util.List;

public interface KnowledgeSearchService {

    List<KnowledgeSearchResult> search(String query, Integer topK);
}
