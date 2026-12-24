package com.smarthome.ai.dto.llm;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * 一轮大模型调用的结构化结果
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LlmChatResult(
        String content,
        List<LlmToolCall> toolCalls,
        String finishReason,
        LlmUsage usage) {

    public boolean hasToolCalls() {
        return toolCalls != null && !toolCalls.isEmpty();
    }
}
