package com.smarthome.ai.dto.resp.knowledge;

public record KnowledgeChunkPreviewView(
        Long id,
        Integer chunkIndex,
        String content,
        Integer charCount,
        Integer pageNo,
        String section) {
}
