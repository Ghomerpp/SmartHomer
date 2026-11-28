package com.smarthome.ai.tool;

import java.util.Map;

/**
 * 大模型工具函数统一接口
 */
public interface BaseTool {

    /**
     * 工具名，对应 Function Calling 的 function.name
     */
    String getToolName();

    /**
     * 工具描述，给大模型判断何时调用
     */
    String getToolDescription();

    /**
     * 参数的 JSON Schema 字符串
     */
    String getParametersSchema();

    /**
     * 执行工具，参数必须在本层完成合法性校验
     */
    ToolResult execute(Map<String, Object> args);
}
