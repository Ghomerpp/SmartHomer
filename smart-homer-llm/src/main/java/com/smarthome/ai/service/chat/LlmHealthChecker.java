package com.smarthome.ai.service.chat;

import com.smarthome.ai.config.LlmConfigService;
import com.smarthome.ai.config.LlmHealthTracker;
import com.smarthome.ai.config.LlmProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 后台主动探测 provider 是否可用，避免用户请求自己承担失败探测的等待时间。
 * 探测成功会立即清除冷却状态，所以 provider 恢复后最多一个探测周期就能重新使用。
 */
@Component
public class LlmHealthChecker {

    private static final Logger log = LoggerFactory.getLogger(LlmHealthChecker.class);

    private final LlmConfigService configService;
    private final LlmModelCatalog modelCatalog;
    private final LlmHealthTracker healthTracker;
    private final LlmProperties llmProperties;

    public LlmHealthChecker(LlmConfigService configService,
                            LlmModelCatalog modelCatalog,
                            LlmHealthTracker healthTracker,
                            LlmProperties llmProperties) {
        this.configService = configService;
        this.modelCatalog = modelCatalog;
        this.healthTracker = healthTracker;
        this.llmProperties = llmProperties;
    }

    @Scheduled(
            initialDelayString = "${llm.health-check-initial-delay-ms:5000}",
            fixedDelayString = "${llm.health-check-interval-ms:20000}")
    public void checkAll() {
        if (!llmProperties.isFailoverEnabled()) {
            return;
        }
        for (String provider : configService.providerNames()) {
            boolean available = modelCatalog.probe(provider);
            if (available) {
                healthTracker.recordSuccess(provider);
            } else {
                healthTracker.recordFailure(provider);
            }
            log.debug("provider 健康检查: provider={}, available={}", provider, available);
        }
    }
}
