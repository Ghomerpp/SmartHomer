package com.smarthome.ai.hotel.api.event;

/**
 * 退房事件：清洁域、对话域、偏好域按需监听，避免酒店域直接依赖这些业务域。
 */
public record StayCheckedOutEvent(
        Long stayId,
        Long roomId,
        Long hotelId,
        Long guestId,
        int totalNights,
        boolean extractionEligible,
        boolean checkedOutNow) {
}
