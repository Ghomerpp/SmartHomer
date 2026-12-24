package com.smarthome.ai.service.preference;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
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

@Component
public class PreferenceExtractionWorker {

    private static final Logger log = LoggerFactory.getLogger(PreferenceExtractionWorker.class);

    private final PreferenceExtractionJobMapper jobMapper;
    private final PreferenceExtractionService extractionService;
    private final GuestProperties properties;
    private final PreferenceQueueProperties queueProperties;

    public PreferenceExtractionWorker(PreferenceExtractionJobMapper jobMapper,
                                      PreferenceExtractionService extractionService,
                                      GuestProperties properties,
                                      PreferenceQueueProperties queueProperties) {
        this.jobMapper = jobMapper;
        this.extractionService = extractionService;
        this.properties = properties;
        this.queueProperties = queueProperties;
    }

    @Scheduled(
            initialDelayString = "${guest.extraction-initial-delay-ms:15000}",
            fixedDelayString = "${guest.extraction-interval-ms:30000}")
    public void poll() {
        if (!properties.isExtractionEnabled()) {
            return;
        }
        try {
            LocalDateTime fallbackBefore = LocalDateTime.now()
                    .minusSeconds(Math.max(30, queueProperties.getFallbackOlderThanSeconds()));
            LambdaQueryWrapper<PreferenceExtractionJob> wrapper =
                    new LambdaQueryWrapper<PreferenceExtractionJob>()
                            .eq(PreferenceExtractionJob::getStatus, "PENDING")
                            .orderByAsc(PreferenceExtractionJob::getId)
                            .last("LIMIT 5");
            // 队列开启时，这里只做兜底，避免和 Stream 消费者抢新任务
            if (queueProperties.isEnabled()) {
                wrapper.lt(PreferenceExtractionJob::getCreatedAt, fallbackBefore);
            }
            List<PreferenceExtractionJob> jobs = jobMapper.selectList(wrapper);
            for (PreferenceExtractionJob job : jobs) {
                try {
                    extractionService.runJob(job.getId());
                } catch (Exception e) {
                    log.error("偏好抽取任务执行异常: jobId={}", job.getId(), e);
                }
            }
        } catch (Exception e) {
            log.error("偏好抽取轮询异常", e);
        }
    }
}
