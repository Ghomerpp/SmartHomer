package com.smarthome.ai.dto.llm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 模型返回的工具调用请求；arguments 是 JSON 字符串，需要业务层解析并校验
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record LlmToolCall(String id, String type, Function function) {

    public static final String TYPE_FUNCTION = "function";

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Function(String name, String arguments) {
    }
}
