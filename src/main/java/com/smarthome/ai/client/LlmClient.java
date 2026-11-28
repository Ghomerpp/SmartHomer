package com.smarthome.ai.client;

import com.smarthome.ai.dto.llm.LlmChatResult;
import com.smarthome.ai.dto.llm.LlmMessage;
import com.smarthome.ai.dto.llm.LlmTool;

import java.util.List;
import java.util.function.Consumer;

/**
 * 大模型调用抽象：业务层只依赖此接口，厂商实现可替换
 */
public interface LlmClient {

    /**
     * 发送一轮对话并返回模型结果，系统提示词由实现自动注入
     *
     * @param messages 对话消息（不含 system message）
     * @param tools    可用工具定义，为空表示本次不启用 Function Calling
     */
    LlmChatResult chat(List<LlmMessage> messages, List<LlmTool> tools);

    /**
     * 指定 temperature 的非流式调用，用于偏好抽取等需要确定性的任务。
     */
    LlmChatResult chat(List<LlmMessage> messages, List<LlmTool> tools, Double temperature);

    /**
     * 不注入系统提示词的非流式调用，用于偏好抽取等独立任务。
     */
    LlmChatResult chatRaw(List<LlmMessage> messages, Double temperature);

    /**
     * 流式发送一轮对话：每收到一段文本就调用 onDelta，结束后返回完整结果。
     * 工具调用碎片由实现负责拼接，业务层只在结束时拿到完整的 toolCalls。
     */
    LlmChatResult chatStream(List<LlmMessage> messages, List<LlmTool> tools, Consumer<String> onDelta);
}
