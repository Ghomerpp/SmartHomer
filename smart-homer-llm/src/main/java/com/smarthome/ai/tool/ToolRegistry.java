package com.smarthome.ai.tool;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.dto.llm.LlmTool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工具注册与分发：向大模型提供工具定义，并把模型的调用请求路由到具体工具
 */
@Component
public class ToolRegistry {

    private static final Logger log = LoggerFactory.getLogger(ToolRegistry.class);

    private final ObjectMapper objectMapper;
    private final Map<String, BaseTool> tools;
    private final List<LlmTool> toolDefinitions;

    public ToolRegistry(List<BaseTool> toolList, ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        Map<String, BaseTool> registered = new LinkedHashMap<>();
        for (BaseTool tool : toolList) {
            BaseTool existing = registered.putIfAbsent(tool.getToolName(), tool);
            if (existing != null) {
                throw new IllegalStateException("工具名重复: " + tool.getToolName());
            }
        }
        this.tools = Collections.unmodifiableMap(registered);
        this.toolDefinitions = registered.values().stream()
                .map(this::toDefinition)
                .toList();
        log.info("已注册 {} 个工具: {}", registered.size(), registered.keySet());
    }

    public List<LlmTool> getToolDefinitions() {
        return toolDefinitions;
    }

    public ToolResult execute(String toolName, String argumentsJson) {
        BaseTool tool = tools.get(toolName);
        if (tool == null) {
            log.warn("未知工具: {}", toolName);
            return ToolResult.failure("不支持的工具: " + toolName);
        }

        Map<String, Object> args;
        try {
            args = parseArguments(argumentsJson);
        } catch (JsonProcessingException e) {
            log.warn("工具参数解析失败: tool={}, arguments={}", toolName, argumentsJson);
            return ToolResult.failure("工具参数格式错误");
        }
        return tool.execute(args);
    }

    private Map<String, Object> parseArguments(String argumentsJson) throws JsonProcessingException {
        if (!StringUtils.hasText(argumentsJson) || "null".equals(argumentsJson.trim())) {
            return Collections.emptyMap();
        }
        Map<String, Object> args = objectMapper.readValue(
                argumentsJson, new TypeReference<Map<String, Object>>() {
                });
        return args == null ? Collections.emptyMap() : args;
    }

    private LlmTool toDefinition(BaseTool tool) {
        if (!StringUtils.hasText(tool.getParametersSchema())) {
            throw new IllegalStateException("工具 " + tool.getToolName() + " 缺少 parameters schema");
        }
        try {
            JsonNode schema = objectMapper.readTree(tool.getParametersSchema());
            return LlmTool.function(tool.getToolName(), tool.getToolDescription(), schema);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(
                    "工具 " + tool.getToolName() + " 的 parameters schema 不是合法 JSON", e);
        }
    }
}
