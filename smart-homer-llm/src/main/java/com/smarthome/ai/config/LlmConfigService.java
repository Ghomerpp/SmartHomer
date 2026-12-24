package com.smarthome.ai.config;

import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.dto.resp.chat.LlmConfigView;
import com.smarthome.ai.dto.resp.chat.LlmProviderView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 运行时大模型配置：保存所有 provider 的连接参数，并维护当前生效的 provider + 模型。
 * 切换只改内存，下一次调用立即生效，不需要重启。
 */
@Service
public class LlmConfigService {

    private static final Logger log = LoggerFactory.getLogger(LlmConfigService.class);

    private final Map<String, LlmSettings> providers;
    private final LlmHealthTracker healthTracker;
    private volatile ActiveSelection active;
    private volatile ActiveSelection effective;

    public LlmConfigService(LlmProperties properties, LlmHealthTracker healthTracker) {
        this.healthTracker = healthTracker;
        Map<String, LlmSettings> configured = new LinkedHashMap<>();
        properties.getProviders().forEach((name, provider) -> {
            if (!StringUtils.hasText(provider.getBaseUrl())) {
                throw new IllegalStateException("llm.providers." + name + ".base-url 未配置");
            }
            if (!StringUtils.hasText(provider.getModel())) {
                throw new IllegalStateException("llm.providers." + name + ".model 未配置");
            }
            configured.put(name, new LlmSettings(name, provider.getBaseUrl(),
                    provider.getApiKey(), provider.getModel()));
        });
        if (configured.isEmpty()) {
            throw new IllegalStateException("没有配置任何大模型 provider（llm.providers）");
        }
        this.providers = Collections.unmodifiableMap(configured);

        String activeName = StringUtils.hasText(properties.getActive())
                ? properties.getActive() : configured.keySet().iterator().next();
        LlmSettings defaultProvider = configured.get(activeName);
        if (defaultProvider == null) {
            throw new IllegalStateException("llm.active 指向不存在的 provider: " + activeName);
        }
        this.active = new ActiveSelection(activeName, defaultProvider.model());
        this.effective = this.active;
        log.info("大模型 provider 已加载: active={}, model={}, providers={}",
                activeName, defaultProvider.model(), configured.keySet());
        configured.values().forEach(p -> log.info(
                "provider[{}]: baseUrl={}, defaultModel={}, apiKey={}",
                p.provider(), p.baseUrl(), p.model(),
                StringUtils.hasText(p.apiKey()) ? "已配置" : "未配置"));
    }

    /**
     * 返回一次完整快照，保证 baseUrl/apiKey/model 来自同一次切换。
     */
    public LlmSettings current() {
        ActiveSelection selection = active;
        LlmSettings provider = providers.get(selection.provider());
        return new LlmSettings(provider.provider(), provider.baseUrl(),
                provider.apiKey(), selection.model());
    }

    public List<String> providerNames() {
        return List.copyOf(providers.keySet());
    }

    public LlmSettings provider(String name) {
        LlmSettings settings = providers.get(name);
        if (settings == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "未知的大模型 provider: " + name);
        }
        return settings;
    }

    /**
     * 故障转移候选：当前 provider 排第一，其余按配置顺序排在后面。
     */
    public List<LlmSettings> candidates() {
        ActiveSelection selection = active;
        LlmSettings activeProvider = providers.get(selection.provider());
        List<LlmSettings> ordered = new ArrayList<>(providers.size());
        ordered.add(new LlmSettings(activeProvider.provider(), activeProvider.baseUrl(),
                activeProvider.apiKey(), selection.model()));
        providers.values().stream()
                .filter(p -> !p.provider().equals(selection.provider()))
                .forEach(ordered::add);
        return ordered;
    }

    public synchronized LlmConfigView switchTo(String providerName, String model) {
        LlmSettings provider = provider(providerName);
        String targetModel = StringUtils.hasText(model) ? model.trim() : provider.model();
        active = new ActiveSelection(providerName, targetModel);
        effective = active;
        // 手动选择表示用户希望立即尝试该 provider，清掉它的冷却状态
        healthTracker.reset(providerName);
        log.info("大模型已切换: provider={}, model={}", providerName, targetModel);
        return describe();
    }

    /**
     * 记录最近一次真正调用成功的 provider，用于页面上显示“实际生效的模型”。
     */
    public void recordEffective(LlmSettings settings) {
        effective = new ActiveSelection(settings.provider(), settings.model());
    }

    public LlmConfigView describe() {
        ActiveSelection selection = active;
        ActiveSelection actual = effective;
        List<LlmProviderView> views = providers.values().stream()
                .map(p -> new LlmProviderView(p.provider(), p.baseUrl(), p.model(),
                        StringUtils.hasText(p.apiKey()), healthTracker.isAvailable(p.provider())))
                .toList();
        return new LlmConfigView(selection.provider(), selection.model(),
                actual.provider(), actual.model(), views);
    }

    private record ActiveSelection(String provider, String model) {
    }
}
