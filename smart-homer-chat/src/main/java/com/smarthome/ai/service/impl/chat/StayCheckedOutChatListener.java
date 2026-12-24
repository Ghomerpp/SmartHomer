package com.smarthome.ai.service.impl.chat;

import com.smarthome.ai.hotel.api.event.StayCheckedOutEvent;
import com.smarthome.ai.service.chat.ChatService;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class StayCheckedOutChatListener {

    private final ChatService chatService;

    public StayCheckedOutChatListener(ChatService chatService) {
        this.chatService = chatService;
    }

    @EventListener
    public void onStayCheckedOut(StayCheckedOutEvent event) {
        chatService.closeStaySession(event.stayId());
    }
}
