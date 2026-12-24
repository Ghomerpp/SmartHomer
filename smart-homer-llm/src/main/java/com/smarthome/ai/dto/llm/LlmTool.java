package com.smarthome.ai.dto.llm;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * 传给大模型的工具定义，parameters 为 JSON Schema
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LlmTool(String type, Function function) {

    public static final String TYPE_FUNCTION = "function";

    public static LlmTool function(String name, String description, JsonNode parameters) {
        return new LlmTool(TYPE_FUNCTION, new Function(name, description, parameters));
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Function(String name, String description, JsonNode parameters) {
    }
}
