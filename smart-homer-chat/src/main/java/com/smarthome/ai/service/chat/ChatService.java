package com.smarthome.ai.service.chat;

import com.smarthome.ai.dto.resp.chat.ChatMessageView;
import com.smarthome.ai.dto.resp.chat.ChatSessionView;

import java.util.List;
import java.util.function.Consumer;

/**
 * 对话编排：会话记忆 + 大模型 + 工具调用循环
 */
public interface ChatService {

    /**
     * 执行一轮对话
     *
     * @param sessionId   会话 ID
     * @param userMessage 用户输入
     * @return 最终回复文本
     */
    String chat(String sessionId, String userMessage);

    /**
     * 流式执行一轮对话：模型每输出一段文本就回调 onDelta。
     */
    void chatStream(String sessionId, String userMessage, Consumer<String> onDelta);

    /**
     * 创建或校验某次入住专属的房间会话，返回服务端生成的 sessionId。
     * 会话与入住记录绑定，不同入住之间互不可见。
     */
    String ensureStaySession(Long stayId);

    /**
     * 房间流式对话：在设备上下文之外注入住客偏好，会话必须属于指定入住。
     */
    void chatStreamForStay(String sessionId, Long stayId, String userMessage,
                           String extraSystemContext, Consumer<String> onDelta);

    /**
     * 加载某次入住会话的消息。
     */
    List<ChatMessageView> loadStayMessages(String sessionId, Long stayId);

    /**
     * 退房时关闭该入住的会话；消息保留，供偏好抽取与保留期清理使用。
     */
    void closeStaySession(Long stayId);

    /**
     * 最近会话列表，最多保留 10 条。
     */
    List<ChatSessionView> listSessions();

    /**
     * 加载某个会话的消息，用于刷新页面后恢复对话。
     */
    List<ChatMessageView> loadMessages(String sessionId);

    /**
     * 删除会话及其消息。
     */
    void deleteSession(String sessionId);

    /**
     * 重命名或置顶会话；只更新传入的字段。
     */
    ChatSessionView updateSession(String sessionId, String title, Boolean pinned);
}
