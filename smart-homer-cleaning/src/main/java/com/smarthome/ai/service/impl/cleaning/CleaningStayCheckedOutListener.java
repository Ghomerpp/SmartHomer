package com.smarthome.ai.service.impl.cleaning;

import com.smarthome.ai.hotel.api.event.StayCheckedOutEvent;
import com.smarthome.ai.service.cleaning.CleaningService;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class CleaningStayCheckedOutListener {

    private final CleaningService cleaningService;

    public CleaningStayCheckedOutListener(CleaningService cleaningService) {
        this.cleaningService = cleaningService;
    }

    @EventListener
    public void onStayCheckedOut(StayCheckedOutEvent event) {
        if (event.checkedOutNow()) {
            cleaningService.requestForCheckout(event.roomId(), event.stayId(), event.guestId());
        }
    }
}
