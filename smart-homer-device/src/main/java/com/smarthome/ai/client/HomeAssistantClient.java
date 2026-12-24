package com.smarthome.ai.client;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.config.HomeAssistantProperties;
import com.smarthome.ai.dto.ha.HomeAssistantState;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Home Assistant REST API 封装：只负责发请求和解析响应，不做业务判断
 */
@Component
public class HomeAssistantClient {

    private static final Logger log = LoggerFactory.getLogger(HomeAssistantClient.class);

    private static final MediaType JSON_MEDIA_TYPE = MediaType.get("application/json; charset=utf-8");
    private static final int MAX_ERROR_BODY_LENGTH = 500;

    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final HomeAssistantProperties properties;

    public HomeAssistantClient(@Qualifier("homeAssistantHttpClient") OkHttpClient httpClient,
                               ObjectMapper objectMapper,
                               HomeAssistantProperties properties) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public List<HomeAssistantState> getStates() {
        String body = execute(buildGetRequest("api/states"), "GET /api/states");
        try {
            return objectMapper.readValue(body, new TypeReference<List<HomeAssistantState>>() {
            });
        } catch (JsonProcessingException e) {
            log.error("解析 Home Assistant 状态失败: body={}", abbreviate(body), e);
            throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "Home Assistant 状态数据格式异常", e);
        }
    }

    public HomeAssistantState getState(String entityId) {
        if (!StringUtils.hasText(entityId)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "entity_id 不能为空");
        }
        String body = execute(buildGetRequest("api/states/" + entityId), "GET /api/states/" + entityId);
        try {
            return objectMapper.readValue(body, HomeAssistantState.class);
        } catch (JsonProcessingException e) {
            log.error("解析 Home Assistant 状态失败: entityId={}, body={}", entityId, abbreviate(body), e);
            throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "Home Assistant 状态数据格式异常", e);
        }
    }

    public void callService(String domain, String service, Map<String, Object> payload) {
        String json;
        try {
            json = objectMapper.writeValueAsString(payload == null ? Map.of() : payload);
        } catch (JsonProcessingException e) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "构造 Home Assistant 请求失败", e);
        }

        String path = "api/services/" + domain + "/" + service;
        Request request = new Request.Builder()
                .url(buildUrl(path))
                .header("Authorization", "Bearer " + properties.getToken())
                .header("Accept", "application/json")
                .post(RequestBody.create(json, JSON_MEDIA_TYPE))
                .build();

        Object entityId = payload == null ? null : payload.get("entity_id");
        log.info("调用 Home Assistant: domain={}, service={}, entityId={}", domain, service, entityId);
        execute(request, "POST " + path);
    }

    private Request buildGetRequest(String path) {
        requireConfigured();
        return new Request.Builder()
                .url(buildUrl(path))
                .header("Authorization", "Bearer " + properties.getToken())
                .header("Accept", "application/json")
                .get()
                .build();
    }

    private void requireConfigured() {
        if (!StringUtils.hasText(properties.getToken())) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "Home Assistant token 未配置");
        }
    }

    private HttpUrl buildUrl(String path) {
        String baseUrl = properties.getBaseUrl();
        if (!StringUtils.hasText(baseUrl)) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "Home Assistant base-url 未配置");
        }
        String normalized = baseUrl.endsWith("/")
                ? baseUrl.substring(0, baseUrl.length() - 1)
                : baseUrl;
        HttpUrl base = HttpUrl.parse(normalized);
        if (base == null) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "Home Assistant base-url 格式错误");
        }
        return base.newBuilder().addPathSegments(path).build();
    }

    private String execute(Request request, String action) {
        try (Response response = httpClient.newCall(request).execute()) {
            String body = response.body() == null ? "" : response.body().string();
            if (!response.isSuccessful()) {
                log.error("Home Assistant 调用失败: action={}, status={}, body={}",
                        action, response.code(), abbreviate(body));
                throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE,
                        "Home Assistant 调用失败（HTTP " + response.code() + "）");
            }
            return body;
        } catch (IOException e) {
            log.error("Home Assistant 网络异常: action={}", action, e);
            throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "Home Assistant 暂不可用", e);
        }
    }

    private String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= MAX_ERROR_BODY_LENGTH
                ? text
                : text.substring(0, MAX_ERROR_BODY_LENGTH) + "...";
    }
}
