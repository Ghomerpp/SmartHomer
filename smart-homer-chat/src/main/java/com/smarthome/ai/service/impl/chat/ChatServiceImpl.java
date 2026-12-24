package com.smarthome.ai.service.impl.chat;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.client.LlmClient;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.dto.llm.LlmChatResult;
import com.smarthome.ai.dto.llm.LlmMessage;
import com.smarthome.ai.dto.llm.LlmToolCall;
import com.smarthome.ai.dto.llm.LlmUsage;
import com.smarthome.ai.dto.resp.chat.ChatMessageView;
import com.smarthome.ai.dto.resp.chat.ChatSessionView;
import com.smarthome.ai.entity.chat.ChatMessage;
import com.smarthome.ai.entity.chat.ChatSession;
import com.smarthome.ai.mapper.chat.ChatMessageMapper;
import com.smarthome.ai.mapper.chat.ChatSessionMapper;
import com.smarthome.ai.service.chat.ChatService;
import com.smarthome.ai.service.device.DeviceService;
import com.smarthome.ai.tool.ToolRegistry;
import com.smarthome.ai.tool.ToolResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;

@Service
public class ChatServiceImpl implements ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatServiceImpl.class);

    private static final long LOCAL_USER_ID = 1L;
    private static final String DEFAULT_PERSONA = "home";
    private static final String ROOM_PERSONA = "room";
    private static final String ROOM_SESSION_PREFIX = "room-";
    private static final String ROLE_USER = "user";
    private static final String ROLE_ASSISTANT = "assistant";
    private static final int HISTORY_LIMIT = 20;
    private static final int MAX_TOOL_ROUNDS = 5;
    private static final int TITLE_MAX_LENGTH = 20;
    private static final int MAX_SESSIONS = 10;
    private static final int MAX_DISPLAY_MESSAGES = 200;
    private static final int SESSION_TITLE_MAX_LENGTH = 128;
    private static final Pattern SUCCESS_CLAIM =
            Pattern.compile("(已经|已)(把|打开|关闭|调|设置|开启|关掉|执行)");

    private final LlmClient llmClient;
    private final ToolRegistry toolRegistry;
    private final ChatSessionMapper chatSessionMapper;
    private final ChatMessageMapper chatMessageMapper;
    private final ObjectMapper objectMapper;
    private final DeviceService deviceService;

    public ChatServiceImpl(LlmClient llmClient,
                           ToolRegistry toolRegistry,
                           ChatSessionMapper chatSessionMapper,
                           ChatMessageMapper chatMessageMapper,
                           ObjectMapper objectMapper,
                           DeviceService deviceService) {
        this.llmClient = llmClient;
        this.toolRegistry = toolRegistry;
        this.chatSessionMapper = chatSessionMapper;
        this.chatMessageMapper = chatMessageMapper;
        this.objectMapper = objectMapper;
        this.deviceService = deviceService;
    }

    @Override
    public String chat(String sessionId, String userMessage) {
        if (!StringUtils.hasText(sessionId)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "sessionId 不能为空");
        }
        if (!StringUtils.hasText(userMessage)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "消息不能为空");
        }

        ensureSession(sessionId, userMessage, null);
        saveMessage(sessionId, ROLE_USER, userMessage, null);

        List<LlmMessage> messages = new ArrayList<>();
        messages.add(LlmMessage.system(deviceService.buildDeviceContext()));
        messages.addAll(loadHistory(sessionId));
        long startNanos = System.nanoTime();

        LlmChatResult result = llmClient.chat(messages, toolRegistry.getToolDefinitions());
        int toolRounds = 0;
        boolean toolExecuted = false;
        while (result.hasToolCalls()) {
            if (++toolRounds > MAX_TOOL_ROUNDS) {
                throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "工具调用次数过多，请换个说法再试");
            }

            messages.add(LlmMessage.assistant(result.content(), result.toolCalls()));
            for (LlmToolCall toolCall : result.toolCalls()) {
                if (toolCall.function() == null) {
                    log.warn("忽略无效工具调用: id={}", toolCall.id());
                    continue;
                }
                ToolResult toolResult = toolRegistry.execute(
                        toolCall.function().name(), toolCall.function().arguments());
                toolExecuted = true;
                messages.add(LlmMessage.tool(toolCall.id(), serialize(toolResult)));
            }
            result = llmClient.chat(messages, toolRegistry.getToolDefinitions());
        }

        String answer = StringUtils.hasText(result.content())
                ? result.content()
                : "抱歉，我没有理解您的意思，可以换个说法再试一次。";
        if (!toolExecuted && SUCCESS_CLAIM.matcher(answer).find()) {
            log.warn("模型未调用工具却声称执行成功，已拦截: sessionId={}, answer={}", sessionId, answer);
            answer = "抱歉，我还没有实际执行设备操作。请再试一次，或者确认设备是否在线。";
        }
        saveMessage(sessionId, ROLE_ASSISTANT, answer, result.usage());

        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000;
        log.info("对话完成: sessionId={}, toolRounds={}, elapsedMs={}", sessionId, toolRounds, elapsedMs);
        return answer;
    }

    @Override
    public void chatStream(String sessionId, String userMessage, Consumer<String> onDelta) {
        stream(sessionId, userMessage, null, null, onDelta);
    }

    @Override
    public void chatStreamForStay(String sessionId, Long stayId, String userMessage,
                                  String extraSystemContext, Consumer<String> onDelta) {
        if (stayId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "stayId 不能为空");
        }
        stream(sessionId, userMessage, stayId, extraSystemContext, onDelta);
    }

    @Override
    public String ensureStaySession(Long stayId) {
        if (stayId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "stayId 不能为空");
        }
        String sessionId = ROOM_SESSION_PREFIX + stayId;
        ChatSession session = chatSessionMapper.selectOne(
                new LambdaQueryWrapper<ChatSession>().eq(ChatSession::getSessionId, sessionId));
        LocalDateTime now = LocalDateTime.now();
        if (session == null) {
            ChatSession created = new ChatSession();
            created.setSessionId(sessionId);
            created.setUserId(LOCAL_USER_ID);
            created.setPersona(ROOM_PERSONA);
            created.setGuestStayId(stayId);
            created.setTitle("房间对话 · 入住 " + stayId);
            created.setStatus(1);
            created.setLastActiveAt(now);
            chatSessionMapper.insert(created);
            return sessionId;
        }
        if (!ROOM_PERSONA.equals(session.getPersona())
                || !stayId.equals(session.getGuestStayId())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "会话不属于该入住");
        }
        chatSessionMapper.update(null, new LambdaUpdateWrapper<ChatSession>()
                .eq(ChatSession::getId, session.getId())
                .set(ChatSession::getLastActiveAt, now));
        return sessionId;
    }

    @Override
    public List<ChatMessageView> loadStayMessages(String sessionId, Long stayId) {
        ChatSession session = findStaySession(sessionId, stayId);
        if (session == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "会话不存在");
        }
        return loadMessagesInternal(sessionId);
    }

    @Override
    public void closeStaySession(Long stayId) {
        if (stayId == null) {
            return;
        }
        chatSessionMapper.update(null, new LambdaUpdateWrapper<ChatSession>()
                .eq(ChatSession::getGuestStayId, stayId)
                .eq(ChatSession::getPersona, ROOM_PERSONA)
                .set(ChatSession::getStatus, 0));
        log.info("入住会话已关闭: stayId={}", stayId);
    }

    private void stream(String sessionId, String userMessage, Long stayId,
                        String extraSystemContext, Consumer<String> onDelta) {
        if (!StringUtils.hasText(sessionId)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "sessionId 不能为空");
        }
        if (!StringUtils.hasText(userMessage)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "消息不能为空");
        }
        if (onDelta == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "流式回调不能为空");
        }

        ensureSession(sessionId, userMessage, stayId);
        saveMessage(sessionId, ROLE_USER, userMessage, null);

        String systemPrompt = deviceService.buildDeviceContext();
        if (StringUtils.hasText(extraSystemContext)) {
            systemPrompt = systemPrompt + "\n\n" + extraSystemContext;
        }
        List<LlmMessage> messages = new ArrayList<>();
        messages.add(LlmMessage.system(systemPrompt));
        messages.addAll(loadHistory(sessionId));
        long startNanos = System.nanoTime();

        StringBuilder fullAnswer = new StringBuilder();
        Consumer<String> forward = delta -> {
            if (delta == null || delta.isEmpty()) {
                return;
            }
            fullAnswer.append(delta);
            onDelta.accept(delta);
        };

        boolean saved = false;
        try {
            LlmChatResult result = llmClient.chatStream(
                    messages, toolRegistry.getToolDefinitions(), forward);
            int toolRounds = 0;
            boolean toolExecuted = false;
            while (result.hasToolCalls()) {
                if (++toolRounds > MAX_TOOL_ROUNDS) {
                    throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "工具调用次数过多，请换个说法再试");
                }

                messages.add(LlmMessage.assistant(result.content(), result.toolCalls()));
                for (LlmToolCall toolCall : result.toolCalls()) {
                    if (toolCall.function() == null) {
                        log.warn("忽略无效工具调用: id={}", toolCall.id());
                        continue;
                    }
                    ToolResult toolResult = toolRegistry.execute(
                            toolCall.function().name(), toolCall.function().arguments());
                    toolExecuted = true;
                    messages.add(LlmMessage.tool(toolCall.id(), serialize(toolResult)));
                }
                result = llmClient.chatStream(
                        messages, toolRegistry.getToolDefinitions(), forward);
            }

            String answer = fullAnswer.toString();
            if (!StringUtils.hasText(answer)) {
                answer = "抱歉，我没有理解您的意思，可以换个说法再试一次。";
                onDelta.accept(answer);
            }
            if (!toolExecuted && SUCCESS_CLAIM.matcher(answer).find()) {
                log.warn("模型未调用工具却声称执行成功，追加更正提示: sessionId={}, answer={}", sessionId, answer);
                String correction = "\n\n（提示：本次没有实际执行设备操作，请确认设备状态。）";
                onDelta.accept(correction);
                answer = answer + correction;
            }

            saveMessage(sessionId, ROLE_ASSISTANT, answer, result.usage());
            saved = true;
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000;
            log.info("流式对话完成: sessionId={}, toolRounds={}, elapsedMs={}, chars={}",
                    sessionId, toolRounds, elapsedMs, answer.length());
        } catch (RuntimeException e) {
            String partial = fullAnswer.toString();
            if (!saved && StringUtils.hasText(partial)) {
                log.warn("流式对话中断，保存已输出内容: sessionId={}, chars={}", sessionId, partial.length());
                saveMessage(sessionId, ROLE_ASSISTANT, partial, null);
            }
            throw e;
        }
    }

    private void ensureSession(String sessionId, String firstMessage, Long stayId) {
        ChatSession session = chatSessionMapper.selectOne(
                new LambdaQueryWrapper<ChatSession>().eq(ChatSession::getSessionId, sessionId));
        String persona = stayId == null ? DEFAULT_PERSONA : ROOM_PERSONA;
        if (session == null) {
            ChatSession created = new ChatSession();
            created.setSessionId(sessionId);
            created.setUserId(LOCAL_USER_ID);
            created.setPersona(persona);
            created.setGuestStayId(stayId);
            created.setTitle(stayId == null ? buildTitle(firstMessage) : "房间对话 · 入住 " + stayId);
            created.setStatus(1);
            created.setLastActiveAt(LocalDateTime.now());
            chatSessionMapper.insert(created);
            return;
        }

        if (session.getUserId() == null || session.getUserId() != LOCAL_USER_ID) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权访问该会话");
        }
        if (!persona.equals(session.getPersona())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "会话类型不匹配");
        }
        if (stayId != null && !stayId.equals(session.getGuestStayId())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "会话不属于该入住");
        }
        chatSessionMapper.update(null, new LambdaUpdateWrapper<ChatSession>()
                .eq(ChatSession::getId, session.getId())
                .set(ChatSession::getLastActiveAt, LocalDateTime.now()));
    }

    @Override
    public List<ChatSessionView> listSessions() {
        return chatSessionMapper.selectList(new LambdaQueryWrapper<ChatSession>()
                        .eq(ChatSession::getUserId, LOCAL_USER_ID)
                        .eq(ChatSession::getPersona, DEFAULT_PERSONA)
                        .orderByDesc(ChatSession::getPinned)
                        .orderByDesc(ChatSession::getLastActiveAt)
                        .orderByDesc(ChatSession::getId)
                        .last("LIMIT " + MAX_SESSIONS))
                .stream()
                .map(this::toSessionView)
                .toList();
    }

    @Override
    public ChatSessionView updateSession(String sessionId, String title, Boolean pinned) {
        ChatSession session = findOwnedSession(sessionId);
        if (session == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "会话不存在");
        }
        if (title == null && pinned == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "没有需要更新的字段");
        }

        LambdaUpdateWrapper<ChatSession> update = new LambdaUpdateWrapper<ChatSession>()
                .eq(ChatSession::getId, session.getId());

        if (title != null) {
            String value = title.strip();
            if (!StringUtils.hasText(value)) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "标题不能为空");
            }
            if (value.length() > SESSION_TITLE_MAX_LENGTH) {
                value = value.substring(0, SESSION_TITLE_MAX_LENGTH);
            }
            update.set(ChatSession::getTitle, value);
        }
        if (pinned != null) {
            update.set(ChatSession::getPinned, pinned ? 1 : 0);
        }

        chatSessionMapper.update(null, update);
        return toSessionView(chatSessionMapper.selectById(session.getId()));
    }

    private ChatSessionView toSessionView(ChatSession session) {
        return new ChatSessionView(session.getSessionId(), session.getTitle(),
                session.getPinned() != null && session.getPinned() == 1,
                session.getLastActiveAt(), session.getCreatedAt());
    }

    @Override
    public List<ChatMessageView> loadMessages(String sessionId) {
        ChatSession session = findOwnedSession(sessionId);
        if (session == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "会话不存在");
        }
        return loadMessagesInternal(sessionId);
    }

    private List<ChatMessageView> loadMessagesInternal(String sessionId) {
        List<ChatMessage> rows = new ArrayList<>(chatMessageMapper.selectList(
                new LambdaQueryWrapper<ChatMessage>()
                        .eq(ChatMessage::getSessionId, sessionId)
                        .in(ChatMessage::getRole, List.of(ROLE_USER, ROLE_ASSISTANT))
                        .orderByDesc(ChatMessage::getCreatedAt)
                        .orderByDesc(ChatMessage::getId)
                        .last("LIMIT " + MAX_DISPLAY_MESSAGES)));
        Collections.reverse(rows);
        return rows.stream()
                .filter(row -> StringUtils.hasText(row.getContent()))
                .map(row -> new ChatMessageView(row.getRole(), row.getContent(), row.getCreatedAt()))
                .toList();
    }

    @Override
    public void deleteSession(String sessionId) {
        ChatSession session = findOwnedSession(sessionId);
        if (session == null) {
            return;
        }
        chatMessageMapper.delete(new LambdaQueryWrapper<ChatMessage>()
                .eq(ChatMessage::getSessionId, sessionId));
        chatSessionMapper.deleteById(session.getId());
        log.info("会话已删除: sessionId={}", sessionId);
    }

    private ChatSession findOwnedSession(String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "sessionId 不能为空");
        }
        ChatSession session = chatSessionMapper.selectOne(
                new LambdaQueryWrapper<ChatSession>().eq(ChatSession::getSessionId, sessionId));
        if (session == null) {
            return null;
        }
        if (session.getUserId() == null || session.getUserId() != LOCAL_USER_ID) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权访问该会话");
        }
        if (!DEFAULT_PERSONA.equals(session.getPersona())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权访问该会话");
        }
        return session;
    }

    private ChatSession findStaySession(String sessionId, Long stayId) {
        if (!StringUtils.hasText(sessionId) || stayId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "会话参数不完整");
        }
        ChatSession session = chatSessionMapper.selectOne(
                new LambdaQueryWrapper<ChatSession>().eq(ChatSession::getSessionId, sessionId));
        if (session == null) {
            return null;
        }
        if (!ROOM_PERSONA.equals(session.getPersona())
                || !stayId.equals(session.getGuestStayId())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "会话不属于该入住");
        }
        return session;
    }


    private List<LlmMessage> loadHistory(String sessionId) {
        List<ChatMessage> rows = new ArrayList<>(chatMessageMapper.selectList(
                new LambdaQueryWrapper<ChatMessage>()
                        .eq(ChatMessage::getSessionId, sessionId)
                        .in(ChatMessage::getRole, List.of(ROLE_USER, ROLE_ASSISTANT))
                        .orderByDesc(ChatMessage::getCreatedAt)
                        .orderByDesc(ChatMessage::getId)
                        .last("LIMIT " + HISTORY_LIMIT)));
        Collections.reverse(rows);
        return rows.stream()
                .filter(row -> StringUtils.hasText(row.getContent()))
                .map(row -> ROLE_USER.equals(row.getRole())
                        ? LlmMessage.user(row.getContent())
                        : LlmMessage.assistant(row.getContent()))
                .toList();
    }

    private void saveMessage(String sessionId, String role, String content, LlmUsage usage) {
        ChatMessage message = new ChatMessage();
        message.setSessionId(sessionId);
        message.setRole(role);
        message.setContent(content);
        if (usage != null) {
            message.setPromptTokens(usage.promptTokens());
            message.setCompletionTokens(usage.completionTokens());
        }
        chatMessageMapper.insert(message);
    }

    private String serialize(ToolResult toolResult) {
        try {
            return objectMapper.writeValueAsString(toolResult);
        } catch (JsonProcessingException e) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "工具结果序列化失败", e);
        }
    }

    private String buildTitle(String message) {
        String trimmed = message.strip();
        return trimmed.length() <= TITLE_MAX_LENGTH
                ? trimmed
                : trimmed.substring(0, TITLE_MAX_LENGTH) + "…";
    }
}
