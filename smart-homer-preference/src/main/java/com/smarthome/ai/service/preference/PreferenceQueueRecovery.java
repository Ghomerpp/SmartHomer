package com.smarthome.ai.service.preference;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.smarthome.ai.config.GuestProperties;
import com.smarthome.ai.config.PreferenceQueueProperties;
import com.smarthome.ai.entity.preference.PreferenceExtractionJob;
import com.smarthome.ai.mapper.preference.PreferenceExtractionJobMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 队列兜底：
 * 1. RUNNING 超时任务重置为 PENDING；
 * 2. 长时间未被消费的 PENDING 任务重新投递。
 */
@Component
public class PreferenceQueueRecovery {

    private static final Logger log = LoggerFactory.getLogger(PreferenceQueueRecovery.class);

    private final PreferenceExtractionJobMapper jobMapper;
    private final PreferenceJobPublisher publisher;
    private final PreferenceQueueProperties properties;
    private final GuestProperties guestProperties;

    public PreferenceQueueRecovery(PreferenceExtractionJobMapper jobMapper,
                                   PreferenceJobPublisher publisher,
                                   PreferenceQueueProperties properties,
                                   GuestProperties guestProperties) {
        this.jobMapper = jobMapper;
        this.publisher = publisher;
        this.properties = properties;
        this.guestProperties = guestProperties;
    }

    @Scheduled(
            initialDelayString = "${preference.queue.recovery-initial-delay-ms:60000}",
            fixedDelayString = "${preference.queue.recovery-interval-ms:300000}")
    public void recover() {
        if (!properties.isEnabled()) {
            return;
        }
        LocalDateTime staleBefore = LocalDateTime.now()
                .minusMinutes(Math.max(1, properties.getRunningTimeoutMinutes()));
        int reset = jobMapper.update(null, new LambdaUpdateWrapper<PreferenceExtractionJob>()
                .eq(PreferenceExtractionJob::getStatus, "RUNNING")
                .lt(PreferenceExtractionJob::getStartedAt, staleBefore)
                .lt(PreferenceExtractionJob::getAttempts, guestProperties.getExtractMaxAttempts())
                .set(PreferenceExtractionJob::getStatus, "PENDING")
                .set(PreferenceExtractionJob::getStartedAt, null)
                .set(PreferenceExtractionJob::getLastError, "stale running reset"));
        if (reset > 0) {
            log.warn("重置卡住的偏好抽取任务: count={}", reset);
        }

        LocalDateTime fallbackBefore = LocalDateTime.now()
                .minusSeconds(Math.max(30, properties.getFallbackOlderThanSeconds()));
        List<PreferenceExtractionJob> pending = jobMapper.selectList(
                new LambdaQueryWrapper<PreferenceExtractionJob>()
                        .eq(PreferenceExtractionJob::getStatus, "PENDING")
                        .lt(PreferenceExtractionJob::getCreatedAt, fallbackBefore)
                        .orderByAsc(PreferenceExtractionJob::getId)
                        .last("LIMIT 50"));
        for (PreferenceExtractionJob job : pending) {
            publisher.publish(job.getId(), job.getStayId(), job.getGuestId());
        }
        if (!pending.isEmpty()) {
            log.info("补投偏好抽取任务: count={}", pending.size());
        }
    }
}
