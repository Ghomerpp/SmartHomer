package com.smarthome.ai.service.impl.preference;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smarthome.ai.entity.preference.PreferenceExtractionJob;
import com.smarthome.ai.event.PreferenceJobCreatedEvent;
import com.smarthome.ai.hotel.api.event.StayCheckedOutEvent;
import com.smarthome.ai.mapper.preference.PreferenceExtractionJobMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class StayCheckedOutPreferenceListener {

    private static final Logger log = LoggerFactory.getLogger(StayCheckedOutPreferenceListener.class);
    private static final String STATUS_PENDING = "PENDING";

    private final PreferenceExtractionJobMapper jobMapper;
    private final ApplicationEventPublisher eventPublisher;

    public StayCheckedOutPreferenceListener(PreferenceExtractionJobMapper jobMapper,
                                            ApplicationEventPublisher eventPublisher) {
        this.jobMapper = jobMapper;
        this.eventPublisher = eventPublisher;
    }

    @EventListener
    public void onStayCheckedOut(StayCheckedOutEvent event) {
        if (!event.extractionEligible()) {
            return;
        }
        PreferenceExtractionJob job = jobMapper.selectOne(
                new LambdaQueryWrapper<PreferenceExtractionJob>()
                        .eq(PreferenceExtractionJob::getStayId, event.stayId()));
        if (job != null) {
            return;
        }
        job = new PreferenceExtractionJob();
        job.setHotelId(event.hotelId());
        job.setGuestId(event.guestId());
        job.setStayId(event.stayId());
        job.setNights(event.totalNights());
        job.setStatus(STATUS_PENDING);
        job.setAttempts(0);
        jobMapper.insert(job);
        eventPublisher.publishEvent(new PreferenceJobCreatedEvent(
                job.getId(), event.stayId(), event.guestId()));
        log.info("退房后创建偏好抽取任务: jobId={}, stayId={}, totalNights={}",
                job.getId(), event.stayId(), event.totalNights());
    }
}
