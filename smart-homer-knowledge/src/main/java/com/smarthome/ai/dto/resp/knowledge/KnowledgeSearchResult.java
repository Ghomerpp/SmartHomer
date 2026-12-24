package com.smarthome.ai.dto.resp.knowledge;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record KnowledgeSearchResult(
        Long chunkId,
        Long documentId,
        String title,
        String content,
        Double score,
        Integer pageNo,
        String section,
        Long knowledgeBaseId,
        String knowledgeBaseName) {
}
