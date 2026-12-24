package com.smarthome.ai.dto.resp.knowledge;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record KnowledgeDocumentView(
        Long id,
        Long knowledgeBaseId,
        String title,
        String fileName,
        String docType,
        String status,
        Integer chunkCount,
        String errorMessage,
        LocalDateTime createdAt,
        LocalDateTime processingFinishedAt) {
}
