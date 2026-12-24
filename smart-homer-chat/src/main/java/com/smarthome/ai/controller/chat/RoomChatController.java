package com.smarthome.ai.controller.chat;

import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.common.security.RoomDeviceContext;
import com.smarthome.ai.common.security.RoomDevicePrincipal;
import com.smarthome.ai.dto.req.chat.RoomChatMessageRequest;
import com.smarthome.ai.dto.resp.chat.ChatMessageView;
import com.smarthome.ai.service.chat.RoomChatService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import com.smarthome.ai.entity.hotel.Room;

/**
 * 房间 AI 对话：复用对话链路，会话按入住隔离。
 * 设备身份由 RoomDeviceAuthFilter 通过 X-Room-Token 注入。
 */
@RestController
@RequestMapping("/api/v1/room-devices/current")
public class RoomChatController {

    private static final Logger log = LoggerFactory.getLogger(RoomChatController.class);

    private final RoomChatService roomChatService;

    public RoomChatController(RoomChatService roomChatService) {
        this.roomChatService = roomChatService;
    }

    @GetMapping("/messages")
    public Result<List<ChatMessageView>> messages() {
        return Result.success(roomChatService.messages());
    }

    @PostMapping(value = "/messages",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = "text/plain;charset=UTF-8")
    public StreamingResponseBody sendMessage(@Valid @RequestBody RoomChatMessageRequest request,
                                             HttpServletResponse response) throws IOException {
        String message = request.message();
        response.setContentType("text/plain;charset=UTF-8");
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");

        // 流式响应会在过滤器清理 ThreadLocal 之后执行，这里先取出设备身份
        RoomDevicePrincipal device = RoomDeviceContext.require();

        String sessionId;
        try {
            sessionId = roomChatService.sessionId(device);
        } catch (BusinessException e) {
            response.setStatus(e.getCode());
            byte[] body = ("抱歉，" + e.getMessage()).getBytes(StandardCharsets.UTF_8);
            return outputStream -> outputStream.write(body);
        }
        String sid = sessionId;
        response.setHeader("X-Session-Id", sid);

        return outputStream -> {
            Writer writer = new OutputStreamWriter(outputStream, StandardCharsets.UTF_8);
            AtomicBoolean clientGone = new AtomicBoolean(false);
            try {
                roomChatService.stream(device, message, delta -> write(writer, delta, sid, clientGone));
            } catch (BusinessException e) {
                if (clientGone.get()) {
                    log.info("房间客户端已断开: sessionId={}", sid);
                    return;
                }
                log.warn("房间对话失败: sessionId={}, reason={}", sid, e.getMessage());
                write(writer, "抱歉，" + e.getMessage(), sid, clientGone);
            } catch (Exception e) {
                if (clientGone.get()) {
                    log.info("房间客户端已断开: sessionId={}", sid);
                    return;
                }
                log.error("房间对话异常: sessionId={}", sid, e);
                write(writer, "抱歉，服务暂时不可用，请稍后再试。", sid, clientGone);
            }
        };
    }

    private void write(Writer writer, String text, String sessionId, AtomicBoolean clientGone) {
        if (clientGone.get()) {
            return;
        }
        try {
            writer.write(text);
            writer.flush();
        } catch (IOException e) {
            clientGone.set(true);
            log.debug("房间客户端已断开: sessionId={}", sessionId);
        }
    }
}
