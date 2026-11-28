package com.smarthome.ai.service;

import com.smarthome.ai.dto.resp.KnowledgeSearchResult;

import java.util.List;

public interface KnowledgeSearchService {

    List<KnowledgeSearchResult> search(String query, Integer topK);
}
