package com.smarthome.ai.dto.resp.knowledge;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record KnowledgeBaseView(
        Long id,
        String name,
        String description,
        Integer status,
        String embeddingModel,
        String embeddingVersion,
        Long documentCount,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
