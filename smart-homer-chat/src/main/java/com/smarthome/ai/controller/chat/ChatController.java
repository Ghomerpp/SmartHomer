package com.smarthome.ai.controller.chat;

import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.dto.req.chat.ChatMessageRequest;
import com.smarthome.ai.dto.req.chat.ChatSessionUpdateRequest;
import com.smarthome.ai.dto.resp.chat.ChatMessageView;
import com.smarthome.ai.dto.resp.chat.ChatSessionView;
import com.smarthome.ai.service.chat.ChatService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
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
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 对话接口：POST 创建消息并以纯文本流式返回回复内容
 */
@RestController
@RequestMapping("/api/v1/chat")
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping(value = "/messages",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = "text/plain;charset=UTF-8")
    public StreamingResponseBody sendMessage(@Valid @RequestBody ChatMessageRequest request,
                                             HttpServletResponse response) {
        String message = request.message();
        String sid = StringUtils.hasText(request.sessionId())
                ? request.sessionId().trim() : UUID.randomUUID().toString();
        response.setContentType("text/plain;charset=UTF-8");
        response.setHeader("X-Session-Id", sid);
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");

        return outputStream -> {
            Writer writer = new OutputStreamWriter(outputStream, StandardCharsets.UTF_8);
            AtomicBoolean clientGone = new AtomicBoolean(false);
            try {
                chatService.chatStream(sid, message,
                        delta -> write(writer, delta, sid, clientGone));
            } catch (BusinessException e) {
                if (clientGone.get()) {
                    log.info("客户端已断开，停止推送: sessionId={}", sid);
                    return;
                }
                log.warn("对话失败: sessionId={}, reason={}", sid, e.getMessage());
                write(writer, "抱歉，" + e.getMessage(), sid, clientGone);
            } catch (Exception e) {
                if (clientGone.get()) {
                    log.info("客户端已断开，停止推送: sessionId={}", sid);
                    return;
                }
                log.error("对话异常: sessionId={}", sid, e);
                write(writer, "抱歉，服务暂时不可用，请稍后再试。", sid, clientGone);
            }
        };
    }

    @GetMapping("/sessions")
    public Result<List<ChatSessionView>> listSessions() {
        return Result.success(chatService.listSessions());
    }

    @GetMapping("/sessions/{sessionId}/messages")
    public Result<List<ChatMessageView>> loadMessages(@PathVariable("sessionId") String sessionId) {
        return Result.success(chatService.loadMessages(sessionId));
    }

    @PatchMapping("/sessions/{sessionId}")
    public Result<ChatSessionView> updateSession(@PathVariable("sessionId") String sessionId,
                                                 @RequestBody ChatSessionUpdateRequest request) {
        return Result.success(chatService.updateSession(sessionId, request.title(), request.pinned()));
    }

    @DeleteMapping("/sessions/{sessionId}")
    public Result<Void> deleteSession(@PathVariable("sessionId") String sessionId) {
        chatService.deleteSession(sessionId);
        return Result.success();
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
            log.debug("客户端已断开，停止写入: sessionId={}", sessionId);
        }
    }
}
