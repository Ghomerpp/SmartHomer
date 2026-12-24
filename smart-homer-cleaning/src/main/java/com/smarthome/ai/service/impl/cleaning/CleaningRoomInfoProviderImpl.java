package com.smarthome.ai.service.impl.cleaning;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smarthome.ai.entity.cleaning.RoomCleaningRequest;
import com.smarthome.ai.hotel.api.RoomCleaningInfoProvider;
import com.smarthome.ai.mapper.cleaning.RoomCleaningRequestMapper;
import org.springframework.stereotype.Component;

@Component
public class CleaningRoomInfoProviderImpl implements RoomCleaningInfoProvider {

    private static final String STATUS_PENDING = "PENDING";

    private final RoomCleaningRequestMapper requestMapper;

    public CleaningRoomInfoProviderImpl(RoomCleaningRequestMapper requestMapper) {
        this.requestMapper = requestMapper;
    }

    @Override
    public PendingCleaning findPending(Long roomId) {
        if (roomId == null) {
            return null;
        }
        RoomCleaningRequest request = requestMapper.selectOne(
                new LambdaQueryWrapper<RoomCleaningRequest>()
                        .eq(RoomCleaningRequest::getRoomId, roomId)
                        .eq(RoomCleaningRequest::getStatus, STATUS_PENDING)
                        .orderByDesc(RoomCleaningRequest::getId)
                        .last("LIMIT 1"));
        if (request == null) {
            return null;
        }
        return new PendingCleaning(request.getSource(), request.getScheduledAt());
    }
}
