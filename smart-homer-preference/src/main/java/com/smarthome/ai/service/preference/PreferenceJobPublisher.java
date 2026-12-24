package com.smarthome.ai.service.preference;

import com.smarthome.ai.config.PreferenceQueueProperties;
import com.smarthome.ai.event.PreferenceJobCreatedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 偏好抽取任务生产者：只投递 jobId，消费时以数据库为准。
 */
@Component
public class PreferenceJobPublisher {

    private static final Logger log = LoggerFactory.getLogger(PreferenceJobPublisher.class);

    private final StringRedisTemplate redisTemplate;
    private final PreferenceQueueProperties properties;

    public PreferenceJobPublisher(StringRedisTemplate redisTemplate,
                                  PreferenceQueueProperties properties) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onJobCreated(PreferenceJobCreatedEvent event) {
        publish(event.jobId(), event.stayId(), event.guestId());
    }

    public void publish(Long jobId, Long stayId, Long guestId) {
        if (!properties.isEnabled() || jobId == null) {
            return;
        }
        Map<String, String> message = new LinkedHashMap<>();
        message.put("jobId", String.valueOf(jobId));
        if (stayId != null) {
            message.put("stayId", String.valueOf(stayId));
        }
        if (guestId != null) {
            message.put("guestId", String.valueOf(guestId));
        }
        message.put("enqueuedAt", LocalDateTime.now().toString());
        try {
            redisTemplate.opsForStream().add(
                    StreamRecords.newRecord().in(properties.getStreamKey()).ofMap(message));
            log.debug("偏好抽取任务已投递消息队列: jobId={}, stream={}",
                    jobId, properties.getStreamKey());
        } catch (Exception e) {
            // 投递失败不阻断退房，数据库 PENDING 任务由兜底扫描补投
            log.warn("偏好抽取任务投递失败，等待兜底扫描: jobId={}, reason={}",
                    jobId, e.getMessage());
        }
    }
}
