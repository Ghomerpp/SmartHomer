package com.smarthome.ai.service.preference;

import com.smarthome.ai.config.PreferenceQueueProperties;
import com.smarthome.ai.entity.preference.PreferenceExtractionJob;
import com.smarthome.ai.mapper.preference.PreferenceExtractionJobMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 偏好抽取消费者：从 Redis Stream 取任务，提交有界线程池执行，完成后 ack。
 * 数据库 job 表仍是事实来源，消息重复或丢失由条件抢占和兜底扫描兜住。
 */
@Component
public class PreferenceStreamConsumer {

    private static final Logger log = LoggerFactory.getLogger(PreferenceStreamConsumer.class);

    private final StringRedisTemplate redisTemplate;
    private final PreferenceExtractionService extractionService;
    private final PreferenceExtractionJobMapper jobMapper;
    private final PreferenceQueueProperties properties;
    private final ThreadPoolTaskExecutor executor;
    private final Semaphore modelSlots;
    private final String consumerName;
    private final AtomicLong lastGroupWarnAt = new AtomicLong(0);
    private volatile boolean groupReady = false;

    public PreferenceStreamConsumer(StringRedisTemplate redisTemplate,
                                    PreferenceExtractionService extractionService,
                                    PreferenceExtractionJobMapper jobMapper,
                                    PreferenceQueueProperties properties,
                                    @Qualifier("preferenceExtractionExecutor") ThreadPoolTaskExecutor executor,
                                    @Qualifier("preferenceModelSemaphore") Semaphore modelSlots) {
        this.redisTemplate = redisTemplate;
        this.extractionService = extractionService;
        this.jobMapper = jobMapper;
        this.properties = properties;
        this.executor = executor;
        this.modelSlots = modelSlots;
        this.consumerName = properties.getConsumerPrefix() + "-" + UUID.randomUUID();
    }

    @Scheduled(
            initialDelayString = "${preference.queue.initial-delay-ms:5000}",
            fixedDelayString = "${preference.queue.poll-interval-ms:1000}")
    public void poll() {
        if (!properties.isEnabled() || !ensureGroup()) {
            return;
        }
        List<MapRecord<String, Object, Object>> records;
        try {
            records = redisTemplate.opsForStream().read(
                    Consumer.from(properties.getGroup(), consumerName),
                    StreamReadOptions.empty()
                            .count(Math.max(1, properties.getBatchSize()))
                            .block(Duration.ofMillis(Math.max(100, properties.getPollBlockMs()))),
                    StreamOffset.create(properties.getStreamKey(), ReadOffset.lastConsumed()));
        } catch (Exception e) {
            warnThrottled("读取偏好抽取消息失败: " + e.getMessage());
            return;
        }
        if (records == null || records.isEmpty()) {
            return;
        }
        for (MapRecord<String, Object, Object> record : records) {
            String jobId = value(record, "jobId");
            if (jobId == null) {
                ack(record.getId().getValue());
                continue;
            }
            try {
                Long id = Long.parseLong(jobId);
                executor.execute(() -> process(record.getId().getValue(), id));
            } catch (Exception e) {
                log.warn("偏好抽取消息格式错误，已丢弃: recordId={}, value={}",
                        record.getId().getValue(), jobId);
                ack(record.getId().getValue());
            }
        }
    }

    private void process(String messageId, Long jobId) {
        boolean acquired = false;
        try {
            modelSlots.acquire();
            acquired = true;
            extractionService.runJob(jobId);
            PreferenceExtractionJob job = jobMapper.selectById(jobId);
            if (job != null && "FAILED".equals(job.getStatus())) {
                publishDead(jobId, job.getLastError());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("偏好抽取线程被中断: jobId={}", jobId);
        } catch (Exception e) {
            log.error("偏好抽取消费者执行异常: jobId={}", jobId, e);
        } finally {
            if (acquired) {
                modelSlots.release();
            }
            ack(messageId);
        }
    }

    private boolean ensureGroup() {
        if (groupReady) {
            return true;
        }
        try {
            redisTemplate.opsForStream().createGroup(
                    properties.getStreamKey(), ReadOffset.from("0-0"), properties.getGroup());
            groupReady = true;
            return true;
        } catch (Exception e) {
            if (isBusyGroup(e)) {
                groupReady = true;
                return true;
            }
        }
        try {
            // Stream 不存在时 createGroup 会失败，先写一条 bootstrap 记录建流
            Map<String, String> bootstrap = new LinkedHashMap<>();
            bootstrap.put("type", "bootstrap");
            redisTemplate.opsForStream().add(
                    StreamRecords.newRecord().in(properties.getStreamKey()).ofMap(bootstrap));
            redisTemplate.opsForStream().createGroup(
                    properties.getStreamKey(), ReadOffset.from("0-0"), properties.getGroup());
            groupReady = true;
            return true;
        } catch (Exception e) {
            if (isBusyGroup(e)) {
                groupReady = true;
                return true;
            }
            warnThrottled("创建偏好抽取消费组失败，等待重试: " + e.getMessage());
            return false;
        }
    }

    private boolean isBusyGroup(Exception e) {
        Throwable current = e;
        while (current != null) {
            String message = current.getMessage();
            if (message != null) {
                String lower = message.toLowerCase();
                if (message.contains("BUSYGROUP") || lower.contains("already exists")) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

    private String value(MapRecord<String, Object, Object> record, String key) {
        Object value = record.getValue().get(key);
        return value == null ? null : String.valueOf(value);
    }

    private void ack(String messageId) {
        try {
            redisTemplate.opsForStream().acknowledge(
                    properties.getStreamKey(), properties.getGroup(), messageId);
        } catch (Exception e) {
            log.warn("偏好抽取消息 ack 失败: messageId={}, reason={}", messageId, e.getMessage());
        }
    }

    private void publishDead(Long jobId, String error) {
        try {
            Map<String, String> message = new LinkedHashMap<>();
            message.put("jobId", String.valueOf(jobId));
            message.put("error", error == null ? "" : error);
            message.put("failedAt", java.time.LocalDateTime.now().toString());
            redisTemplate.opsForStream().add(
                    StreamRecords.newRecord().in(properties.getDeadStreamKey()).ofMap(message));
        } catch (Exception e) {
            log.warn("写入偏好抽取死信失败: jobId={}, reason={}", jobId, e.getMessage());
        }
    }

    private void warnThrottled(String message) {
        long now = System.currentTimeMillis();
        long last = lastGroupWarnAt.get();
        if (now - last > 30_000 && lastGroupWarnAt.compareAndSet(last, now)) {
            log.warn(message);
        }
    }
}
