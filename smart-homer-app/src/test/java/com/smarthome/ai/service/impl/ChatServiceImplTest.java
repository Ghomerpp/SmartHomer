package com.smarthome.ai.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.client.LlmClient;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.dto.llm.LlmChatResult;
import com.smarthome.ai.dto.llm.LlmToolCall;
import com.smarthome.ai.entity.chat.ChatMessage;
import com.smarthome.ai.entity.chat.ChatSession;
import com.smarthome.ai.mapper.chat.ChatMessageMapper;
import com.smarthome.ai.mapper.chat.ChatSessionMapper;
import com.smarthome.ai.service.device.DeviceService;
import com.smarthome.ai.tool.ToolRegistry;
import com.smarthome.ai.tool.ToolResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import com.smarthome.ai.service.impl.chat.ChatServiceImpl;

class ChatServiceImplTest {

    private LlmClient llmClient;
    private ToolRegistry toolRegistry;
    private ChatSessionMapper chatSessionMapper;
    private ChatMessageMapper chatMessageMapper;
    private DeviceService deviceService;
    private ChatServiceImpl chatService;

    @BeforeEach
    void setUp() {
        llmClient = mock(LlmClient.class);
        toolRegistry = mock(ToolRegistry.class);
        chatSessionMapper = mock(ChatSessionMapper.class);
        chatMessageMapper = mock(ChatMessageMapper.class);
        deviceService = mock(DeviceService.class);

        when(chatSessionMapper.selectOne(any())).thenReturn(null);
        when(chatMessageMapper.selectList(any())).thenReturn(List.of());
        when(toolRegistry.getToolDefinitions()).thenReturn(List.of());
        when(deviceService.buildDeviceContext()).thenReturn("当前可控设备：宿舍1，状态：on");

        chatService = new ChatServiceImpl(llmClient, toolRegistry,
                chatSessionMapper, chatMessageMapper, new ObjectMapper(), deviceService);
    }

    @Test
    void shouldReturnModelAnswerAndPersistMessages() {
        when(llmClient.chat(anyList(), anyList()))
                .thenReturn(new LlmChatResult("你好，我是全屋智能管家。", null, "stop", null));

        String answer = chatService.chat("s1", "你好");

        assertThat(answer).isEqualTo("你好，我是全屋智能管家。");
        verify(chatSessionMapper).insert(any(ChatSession.class));
        verify(chatMessageMapper, times(2)).insert(any(ChatMessage.class));
    }

    @Test
    void shouldExecuteToolAndSendResultBackToModel() {
        LlmToolCall toolCall = new LlmToolCall("call_1", "function",
                new LlmToolCall.Function("control_light",
                        "{\"device_name\":\"客厅主灯\",\"power\":\"on\"}"));
        LlmChatResult toolCallResult = new LlmChatResult(null, List.of(toolCall), "tool_calls", null);
        LlmChatResult finalResult = new LlmChatResult("好的，已打开客厅主灯。", null, "stop", null);
        when(llmClient.chat(anyList(), anyList())).thenReturn(toolCallResult, finalResult);
        when(toolRegistry.execute(eq("control_light"), contains("客厅主灯")))
                .thenReturn(ToolResult.success("已打开客厅主灯"));

        String answer = chatService.chat("s1", "打开客厅主灯");

        assertThat(answer).isEqualTo("好的，已打开客厅主灯。");
        verify(toolRegistry).execute(eq("control_light"), contains("客厅主灯"));
        verify(llmClient, times(2)).chat(anyList(), anyList());
    }

    @Test
    void shouldStopWhenToolRoundsExceeded() {
        LlmToolCall toolCall = new LlmToolCall("call_1", "function",
                new LlmToolCall.Function("control_light", "{}"));
        when(llmClient.chat(anyList(), anyList()))
                .thenReturn(new LlmChatResult(null, List.of(toolCall), "tool_calls", null));
        when(toolRegistry.execute(any(), any())).thenReturn(ToolResult.failure("无权限"));

        assertThatThrownBy(() -> chatService.chat("s1", "开灯"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("次数过多");
    }

    @Test
    void shouldBlockSuccessClaimWithoutToolCall() {
        when(llmClient.chat(anyList(), anyList()))
                .thenReturn(new LlmChatResult("好的，已经把客厅灯亮度调到50%了～", null, "stop", null));

        String answer = chatService.chat("s1", "亮度调到50");

        assertThat(answer).contains("没有实际执行");
        verify(toolRegistry, never()).execute(any(), any());
        verify(chatMessageMapper, times(2)).insert(any(ChatMessage.class));
    }

    @Test
    void shouldRejectBlankMessage() {
        assertThatThrownBy(() -> chatService.chat("s1", "  "))
                .isInstanceOf(BusinessException.class);

        verifyNoInteractions(llmClient, chatSessionMapper, chatMessageMapper);
    }

    @Test
    void shouldRejectSessionOwnedByAnotherUser() {
        ChatSession session = new ChatSession();
        session.setId(1L);
        session.setSessionId("s1");
        session.setUserId(2L);
        when(chatSessionMapper.selectOne(any())).thenReturn(session);

        assertThatThrownBy(() -> chatService.chat("s1", "你好"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("无权");

        verify(chatMessageMapper, never()).insert(any(ChatMessage.class));
        verifyNoInteractions(llmClient);
    }

    @Test
    void shouldRejectBlankSessionId() {
        assertThatThrownBy(() -> chatService.chat("", "你好"))
                .isInstanceOf(BusinessException.class);

        verifyNoInteractions(llmClient);
    }
}
