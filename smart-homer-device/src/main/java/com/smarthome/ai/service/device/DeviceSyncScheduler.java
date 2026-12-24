package com.smarthome.ai.service.device;

import com.smarthome.ai.dto.resp.device.DeviceSyncResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 定时设备同步：直接调用 Service，不走 HTTP 接口
 */
@Component
@ConditionalOnProperty(name = "device.sync.enabled", havingValue = "true", matchIfMissing = true)
public class DeviceSyncScheduler {

    private static final Logger log = LoggerFactory.getLogger(DeviceSyncScheduler.class);

    private final DeviceSyncService deviceSyncService;

    public DeviceSyncScheduler(DeviceSyncService deviceSyncService) {
        this.deviceSyncService = deviceSyncService;
    }

    @Scheduled(
            initialDelayString = "${device.sync.initial-delay-ms:10000}",
            fixedDelayString = "${device.sync.interval-ms:300000}")
    public void scheduledSync() {
        DeviceSyncResult result = deviceSyncService.sync();
        if (result.error() != null) {
            log.warn("定时设备同步失败: {}", result.error());
        }
    }
}
