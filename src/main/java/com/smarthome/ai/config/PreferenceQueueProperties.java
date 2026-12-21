package com.smarthome.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 偏好抽取队列与线程池配置。
 *
 * 当前按 Hikari 最大 20 个连接、DeepSeek 4 并发的保守值设置：
 * 批 4、线程 4、模型并发 4、队列 100。
 */
@ConfigurationProperties(prefix = "preference.queue")
public class PreferenceQueueProperties {

    private boolean enabled = true;
    private String streamKey = "preference:extract:stream";
    private String deadStreamKey = "preference:extract:dead";
    private String group = "preference-workers";
    private String consumerPrefix = "worker";
    private int batchSize = 4;
    private long pollIntervalMs = 1000;
    private long pollBlockMs = 500;
    private int threadCore = 4;
    private int threadMax = 4;
    private int queueCapacity = 100;
    private int modelConcurrency = 4;
    private long recoveryIntervalMs = 300000;
    private int runningTimeoutMinutes = 10;
    private long fallbackOlderThanSeconds = 120;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getStreamKey() {
        return streamKey;
    }

    public void setStreamKey(String streamKey) {
        this.streamKey = streamKey;
    }

    public String getDeadStreamKey() {
        return deadStreamKey;
    }

    public void setDeadStreamKey(String deadStreamKey) {
        this.deadStreamKey = deadStreamKey;
    }

    public String getGroup() {
        return group;
    }

    public void setGroup(String group) {
        this.group = group;
    }

    public String getConsumerPrefix() {
        return consumerPrefix;
    }

    public void setConsumerPrefix(String consumerPrefix) {
        this.consumerPrefix = consumerPrefix;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }

    public long getPollIntervalMs() {
        return pollIntervalMs;
    }

    public void setPollIntervalMs(long pollIntervalMs) {
        this.pollIntervalMs = pollIntervalMs;
    }

    public long getPollBlockMs() {
        return pollBlockMs;
    }

    public void setPollBlockMs(long pollBlockMs) {
        this.pollBlockMs = pollBlockMs;
    }

    public int getThreadCore() {
        return threadCore;
    }

    public void setThreadCore(int threadCore) {
        this.threadCore = threadCore;
    }

    public int getThreadMax() {
        return threadMax;
    }

    public void setThreadMax(int threadMax) {
        this.threadMax = threadMax;
    }

    public int getQueueCapacity() {
        return queueCapacity;
    }

    public void setQueueCapacity(int queueCapacity) {
        this.queueCapacity = queueCapacity;
    }

    public int getModelConcurrency() {
        return modelConcurrency;
    }

    public void setModelConcurrency(int modelConcurrency) {
        this.modelConcurrency = modelConcurrency;
    }

    public long getRecoveryIntervalMs() {
        return recoveryIntervalMs;
    }

    public void setRecoveryIntervalMs(long recoveryIntervalMs) {
        this.recoveryIntervalMs = recoveryIntervalMs;
    }

    public int getRunningTimeoutMinutes() {
        return runningTimeoutMinutes;
    }

    public void setRunningTimeoutMinutes(int runningTimeoutMinutes) {
        this.runningTimeoutMinutes = runningTimeoutMinutes;
    }

    public long getFallbackOlderThanSeconds() {
        return fallbackOlderThanSeconds;
    }

    public void setFallbackOlderThanSeconds(long fallbackOlderThanSeconds) {
        this.fallbackOlderThanSeconds = fallbackOlderThanSeconds;
    }
}
