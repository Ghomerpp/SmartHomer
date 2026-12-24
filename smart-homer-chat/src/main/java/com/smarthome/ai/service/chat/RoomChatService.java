package com.smarthome.ai.service.chat;

import com.smarthome.ai.common.security.RoomDevicePrincipal;
import com.smarthome.ai.dto.resp.chat.ChatMessageView;

import java.util.List;
import java.util.function.Consumer;

/**
 * 房间 AI：在住校验 + 入住会话隔离 + 住客偏好注入，底层复用 ChatService。
 */
public interface RoomChatService {

    /**
     * 当前设备所在房间的会话 ID；未入住时抛出业务异常。
     */
    String sessionId(RoomDevicePrincipal device);

    /**
     * 流式执行一轮房间对话。
     */
    void stream(RoomDevicePrincipal device, String message, Consumer<String> onDelta);

    /**
     * 加载当前入住的会话消息。
     */
    List<ChatMessageView> messages();
}
