package com.smarthome.ai.service.chat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.config.LlmConfigService;
import com.smarthome.ai.config.LlmSettings;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 查询 provider 提供的模型列表（OpenAI 兼容的 GET /models）
 */
@Service
public class LlmModelCatalog {

    private static final Logger log = LoggerFactory.getLogger(LlmModelCatalog.class);

    private final LlmConfigService configService;
    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;

    public LlmModelCatalog(LlmConfigService configService, ObjectMapper objectMapper) {
        this.configService = configService;
        this.objectMapper = objectMapper;
        // 模型列表只是辅助信息，单独用短超时，避免 Ollama 不可达时拖慢页面加载
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(Duration.ofSeconds(3))
                .readTimeout(Duration.ofSeconds(8))
                .build();
    }

    public List<String> list(String providerName) {
        LlmSettings settings = configService.provider(providerName);
        try (Response response = httpClient.newCall(buildModelsRequest(settings)).execute()) {
            String body = response.body() == null ? "" : response.body().string();
            if (!response.isSuccessful()) {
                log.warn("获取模型列表失败: provider={}, status={}, body={}", providerName,
                        response.code(), abbreviate(body));
                throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE,
                        "获取模型列表失败（HTTP " + response.code() + "）");
            }
            return parseModels(body);
        } catch (IOException e) {
            log.error("获取模型列表异常: provider={}", providerName, e);
            throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "获取模型列表失败", e);
        }
    }

    /**
     * 后台健康检查用：只关心 provider 当前能不能正常响应，不打印告警。
     */
    public boolean probe(String providerName) {
        try {
            LlmSettings settings = configService.provider(providerName);
            try (Response response = httpClient.newCall(buildModelsRequest(settings)).execute()) {
                return response.isSuccessful();
            }
        } catch (Exception e) {
            log.debug("provider 健康检查失败: provider={}, error={}", providerName, e.toString());
            return false;
        }
    }

    private Request buildModelsRequest(LlmSettings settings) {
        String baseUrl = settings.baseUrl().endsWith("/")
                ? settings.baseUrl().substring(0, settings.baseUrl().length() - 1)
                : settings.baseUrl();
        HttpUrl url = HttpUrl.parse(baseUrl + "/models");
        if (url == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "provider 的 base-url 格式错误");
        }

        Request.Builder builder = new Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json");
        if (StringUtils.hasText(settings.apiKey())) {
            builder.header("Authorization", "Bearer " + settings.apiKey());
        }
        return builder.build();
    }

    private List<String> parseModels(String body) throws IOException {
        JsonNode root = objectMapper.readTree(body);
        List<String> models = new ArrayList<>();

        JsonNode data = root.path("data");
        if (data.isArray()) {
            for (JsonNode node : data) {
                String id = node.path("id").asText("");
                if (StringUtils.hasText(id)) {
                    models.add(id);
                }
            }
            return models;
        }

        // 兼容 Ollama 原生 /api/tags 的返回结构
        JsonNode list = root.path("models");
        if (list.isArray()) {
            for (JsonNode node : list) {
                String name = node.path("name").asText("");
                if (StringUtils.hasText(name)) {
                    models.add(name);
                }
            }
        }
        return models;
    }

    private String abbreviate(String text) {
        return text != null && text.length() > 300 ? text.substring(0, 300) + "..." : text;
    }
}
