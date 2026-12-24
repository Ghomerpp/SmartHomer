package com.smarthome.ai.dto.llm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 与大模型交互的消息，字段命名对应 OpenAI 兼容格式
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record LlmMessage(
        String role,
        String content,
        @JsonProperty("tool_calls") List<LlmToolCall> toolCalls,
        @JsonProperty("tool_call_id") String toolCallId) {

    public static final String ROLE_SYSTEM = "system";
    public static final String ROLE_USER = "user";
    public static final String ROLE_ASSISTANT = "assistant";
    public static final String ROLE_TOOL = "tool";

    public static LlmMessage system(String content) {
        return new LlmMessage(ROLE_SYSTEM, content, null, null);
    }

    public static LlmMessage user(String content) {
        return new LlmMessage(ROLE_USER, content, null, null);
    }

    public static LlmMessage assistant(String content) {
        return new LlmMessage(ROLE_ASSISTANT, content, null, null);
    }

    public static LlmMessage assistant(String content, List<LlmToolCall> toolCalls) {
        return new LlmMessage(ROLE_ASSISTANT, content, toolCalls, null);
    }

    public static LlmMessage tool(String toolCallId, String content) {
        return new LlmMessage(ROLE_TOOL, content, null, toolCallId);
    }
}
