package com.smarthome.ai.tool;

/**
 * 工具执行结果，会作为 tool 消息回传给大模型
 */
public record ToolResult(boolean success, String message, Object data) {

    public static ToolResult success(String message) {
        return new ToolResult(true, message, null);
    }

    public static ToolResult success(String message, Object data) {
        return new ToolResult(true, message, data);
    }

    public static ToolResult failure(String message) {
        return new ToolResult(false, message, null);
    }
}
