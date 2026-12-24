package com.smarthome.ai.hotel.api;

import java.time.LocalDateTime;

/**
 * 清洁域向酒店域提供当前房间待处理清洁信息，避免酒店域直接依赖清洁域 Mapper。
 */
public interface RoomCleaningInfoProvider {

    PendingCleaning findPending(Long roomId);

    record PendingCleaning(String source, LocalDateTime scheduledAt) {
    }
}
