package com.smarthome.ai.service.cleaning;

import com.smarthome.ai.dto.resp.cleaning.CleaningRequestView;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 房间清洁服务：住客/员工登记待清洁，清洁工按请求时间处理。
 */
public interface CleaningService {

    CleaningRequestView requestForRoom(Long roomId, String source, String note,
                                       LocalDateTime scheduledAt);

    CleaningRequestView requestForCheckout(Long roomId, Long stayId, Long guestId);

    List<CleaningRequestView> listPending();

    CleaningRequestView complete(Long requestId);
}
