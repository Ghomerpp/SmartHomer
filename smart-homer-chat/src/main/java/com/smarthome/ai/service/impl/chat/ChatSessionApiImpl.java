package com.smarthome.ai.service.impl.chat;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.smarthome.ai.chat.api.ChatSessionApi;
import com.smarthome.ai.entity.chat.ChatMessage;
import com.smarthome.ai.entity.chat.ChatSession;
import com.smarthome.ai.mapper.chat.ChatMessageMapper;
import com.smarthome.ai.mapper.chat.ChatSessionMapper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Component
public class ChatSessionApiImpl implements ChatSessionApi {

    private final ChatSessionMapper chatSessionMapper;
    private final ChatMessageMapper chatMessageMapper;

    public ChatSessionApiImpl(ChatSessionMapper chatSessionMapper,
                              ChatMessageMapper chatMessageMapper) {
        this.chatSessionMapper = chatSessionMapper;
        this.chatMessageMapper = chatMessageMapper;
    }

    @Override
    public List<ChatTranscriptLine> recentUserMessages(Long stayId, int limit) {
        if (stayId == null || limit <= 0) {
            return List.of();
        }
        List<ChatSession> sessions = chatSessionMapper.selectList(
                new LambdaQueryWrapper<ChatSession>()
                        .eq(ChatSession::getGuestStayId, stayId));
        if (sessions == null || sessions.isEmpty()) {
            return List.of();
        }
        List<String> sessionIds = sessions.stream().map(ChatSession::getSessionId).toList();
        List<ChatMessage> rows = new ArrayList<>(chatMessageMapper.selectList(
                new LambdaQueryWrapper<ChatMessage>()
                        .in(ChatMessage::getSessionId, sessionIds)
                        .eq(ChatMessage::getRole, "user")
                        .orderByDesc(ChatMessage::getCreatedAt)
                        .orderByDesc(ChatMessage::getId)
                        .last("LIMIT " + limit)));
        rows.removeIf(row -> !StringUtils.hasText(row.getContent()));
        Collections.reverse(rows);
        List<ChatTranscriptLine> lines = new ArrayList<>(rows.size());
        for (ChatMessage row : rows) {
            lines.add(new ChatTranscriptLine(row.getId(), row.getRole(), row.getContent()));
        }
        return lines;
    }

    @Override
    public int purgeStayConversation(Long stayId) {
        if (stayId == null) {
            return 0;
        }
        List<ChatSession> sessions = chatSessionMapper.selectList(
                new LambdaQueryWrapper<ChatSession>()
                        .eq(ChatSession::getGuestStayId, stayId));
        if (sessions == null || sessions.isEmpty()) {
            return 0;
        }
        List<String> sessionIds = sessions.stream().map(ChatSession::getSessionId).toList();
        chatMessageMapper.delete(new LambdaQueryWrapper<ChatMessage>()
                .in(ChatMessage::getSessionId, sessionIds));
        chatSessionMapper.delete(new LambdaQueryWrapper<ChatSession>()
                .in(ChatSession::getSessionId, sessionIds));
        return sessions.size();
    }

    @Override
    public SessionBinding findBinding(String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            return null;
        }
        ChatSession session = chatSessionMapper.selectOne(new LambdaQueryWrapper<ChatSession>()
                .eq(ChatSession::getSessionId, sessionId));
        if (session == null) {
            return null;
        }
        return new SessionBinding(session.getId(), session.getSessionId(), session.getGuestStayId());
    }

    @Override
    public void bindSession(String sessionId, Long stayId) {
        if (!StringUtils.hasText(sessionId) || stayId == null) {
            return;
        }
        chatSessionMapper.update(null, new LambdaUpdateWrapper<ChatSession>()
                .eq(ChatSession::getSessionId, sessionId)
                .set(ChatSession::getGuestStayId, stayId));
    }
}
