package com.smarthome.ai.dto.resp.knowledge;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record KnowledgeDocumentPreviewView(
        Long id,
        String title,
        String fileName,
        String docType,
        String status,
        Integer chunkCount,
        String errorMessage,
        LocalDateTime createdAt,
        LocalDateTime processingFinishedAt,
        List<KnowledgeChunkPreviewView> chunks) {
}
