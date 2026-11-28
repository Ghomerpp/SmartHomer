package com.smarthome.ai.config;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 记录 provider 的连续失败次数。达到阈值后进入冷却期，
 * 冷却期内自动跳过该 provider；冷却结束后再尝试一次，成功就恢复。
 */
@Component
public class LlmHealthTracker {

    private final int failureThreshold;
    private final Duration cooldown;
    private final Map<String, FailureState> failures = new ConcurrentHashMap<>();

    public LlmHealthTracker(LlmProperties properties) {
        this.failureThreshold = Math.max(1, properties.getFailureThreshold());
        this.cooldown = Duration.ofSeconds(Math.max(1, properties.getCooldownSeconds()));
    }

    public void recordFailure(String provider) {
        failures.compute(provider, (name, old) -> new FailureState(
                old == null ? 1 : old.count() + 1, Instant.now()));
    }

    public void recordSuccess(String provider) {
        failures.remove(provider);
    }

    public void reset(String provider) {
        failures.remove(provider);
    }

    public boolean isAvailable(String provider) {
        FailureState state = failures.get(provider);
        if (state == null || state.count() < failureThreshold) {
            return true;
        }
        return Instant.now().isAfter(state.lastFailureAt().plus(cooldown));
    }

    private record FailureState(int count, Instant lastFailureAt) {
    }
}
