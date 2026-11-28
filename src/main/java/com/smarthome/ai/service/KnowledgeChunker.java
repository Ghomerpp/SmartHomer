package com.smarthome.ai.service;

import com.smarthome.ai.config.KnowledgeProperties;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 按段落/句子边界切分文本，带少量重叠，避免把一句话拦腰截断
 */
@Service
public class KnowledgeChunker {

    private final KnowledgeProperties properties;

    public KnowledgeChunker(KnowledgeProperties properties) {
        this.properties = properties;
    }

    public List<String> split(String text) {
        if (text == null) {
            return List.of();
        }
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n').trim();
        if (normalized.isEmpty()) {
            return List.of();
        }

        int maxChars = Math.max(100, properties.getChunkMaxChars());
        int overlap = Math.max(0, Math.min(properties.getChunkOverlapChars(), maxChars / 2));

        List<String> chunks = new ArrayList<>();
        int start = 0;
        while (start < normalized.length()) {
            int end = Math.min(start + maxChars, normalized.length());
            if (end < normalized.length()) {
                int boundary = findBoundary(normalized, start, end, maxChars / 2);
                if (boundary > start) {
                    end = boundary;
                }
            }

            String chunk = normalized.substring(start, end).trim();
            if (!chunk.isEmpty()) {
                chunks.add(chunk);
            }
            if (end >= normalized.length()) {
                break;
            }
            start = Math.max(end - overlap, start + 1);
        }
        return chunks;
    }

    private int findBoundary(String text, int start, int end, int minChunkChars) {
        int lowerBound = start + minChunkChars;
        for (int i = end; i > lowerBound; i--) {
            if (i >= 2 && text.charAt(i - 1) == '\n' && text.charAt(i - 2) == '\n') {
                return i;
            }
        }
        for (int i = end; i > lowerBound; i--) {
            char c = text.charAt(i - 1);
            if (c == '。' || c == '！' || c == '？' || c == '.' || c == '!' || c == '?') {
                return i;
            }
        }
        for (int i = end; i > lowerBound; i--) {
            if (Character.isWhitespace(text.charAt(i - 1))) {
                return i;
            }
        }
        return end;
    }
}
