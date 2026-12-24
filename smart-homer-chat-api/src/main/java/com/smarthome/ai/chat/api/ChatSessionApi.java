package com.smarthome.ai.chat.api;

import java.util.List;

/**
 * 对话域对外接口：偏好抽取查询/清理历史，酒店域绑定入住会话。
 */
public interface ChatSessionApi {

    List<ChatTranscriptLine> recentUserMessages(Long stayId, int limit);

    int purgeStayConversation(Long stayId);

    SessionBinding findBinding(String sessionId);

    void bindSession(String sessionId, Long stayId);

    record ChatTranscriptLine(Long id, String role, String content) {
    }

    record SessionBinding(Long id, String sessionId, Long guestStayId) {
    }
}
