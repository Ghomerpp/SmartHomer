package com.smarthome.ai.dto.resp;

public record KnowledgeUploadResult(
        Long id,
        String title,
        String fileName,
        String status,
        Integer chunkCount) {
}
