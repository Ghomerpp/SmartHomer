package com.smarthome.ai.client;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.config.DifyProperties;
import com.smarthome.ai.dto.llm.DifyWorkflowResult;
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
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Dify Workflow 客户端：只负责调用和协议解析，业务任务编排放在各业务模块。
 */
@Component
public class DifyWorkflowClient {

    private static final Logger log = LoggerFactory.getLogger(DifyWorkflowClient.class);
    private static final MediaType JSON_MEDIA_TYPE = MediaType.get("application/json; charset=utf-8");
    private static final String RUN_PATH = "/workflows/run";
    private static final int MAX_ERROR_BODY_LENGTH = 500;

    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final DifyProperties properties;

    public DifyWorkflowClient(@Qualifier("difyHttpClient") OkHttpClient httpClient,
                              ObjectMapper objectMapper,
                              DifyProperties properties) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public DifyWorkflowResult runWorkflow(Map<String, Object> inputs, String user) {
        String baseUrl = properties.getBaseUrl();
        String apiKey = properties.getApiKey();
        if (!StringUtils.hasText(baseUrl) || !StringUtils.hasText(apiKey)) {
            throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE,
                    "Dify 未配置，请检查 dify.base-url 和 dify.api-key");
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("inputs", inputs == null ? Map.of() : inputs);
        payload.put("response_mode", "blocking");
        payload.put("user", StringUtils.hasText(user) ? user : properties.getWorkflowUser());

        String bodyJson;
        try {
            bodyJson = objectMapper.writeValueAsString(payload);
        } catch (IOException e) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "构建 Dify 请求失败", e);
        }

        String url = baseUrl.replaceAll("/+$", "") + RUN_PATH;
        Request request = new Request.Builder()
                .url(url)
                .header("Authorization", "Bearer " + apiKey)
                .post(RequestBody.create(bodyJson, JSON_MEDIA_TYPE))
                .build();

        long startNanos = System.nanoTime();
        try (Response response = httpClient.newCall(request).execute()) {
            String responseBody = response.body() == null ? "" : response.body().string();
            if (!response.isSuccessful()) {
                String error = truncate(responseBody);
                log.warn("Dify Workflow 调用失败: status={}, body={}", response.code(), error);
                throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE,
                        "Dify 工作流调用失败: HTTP " + response.code() + " " + error);
            }
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode dataNode = root.path("data");
            String status = text(dataNode, "status");
            Map<String, Object> outputs = Map.of();
            JsonNode outputsNode = dataNode.path("outputs");
            if (outputsNode != null && outputsNode.isObject()) {
                outputs = objectMapper.convertValue(outputsNode,
                        new TypeReference<Map<String, Object>>() {
                        });
            }
            String runId = firstNonBlank(text(dataNode, "workflow_run_id"),
                    text(root, "workflow_run_id"));
            String error = text(dataNode, "error");
            Double elapsedTime = dataNode.has("elapsed_time") && dataNode.get("elapsed_time").isNumber()
                    ? dataNode.get("elapsed_time").asDouble() : null;
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000;
            log.info("Dify Workflow 调用完成: runId={}, status={}, elapsedMs={}, outputs={}",
                    runId, status, elapsedMs, outputs.keySet());
            return new DifyWorkflowResult(runId, status, outputs, error, elapsedTime);
        } catch (BusinessException e) {
            throw e;
        } catch (IOException e) {
            log.error("Dify Workflow 请求异常: url={}", url, e);
            throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE,
                    "Dify 服务暂时不可用，请稍后再试", e);
        }
    }

    private String text(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value.isTextual()) {
            return value.asText();
        }
        return value.isNull() ? null : value.toString();
    }

    private String firstNonBlank(String first, String second) {
        return StringUtils.hasText(first) ? first : second;
    }

    private String truncate(String value) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        return value.length() > MAX_ERROR_BODY_LENGTH
                ? value.substring(0, MAX_ERROR_BODY_LENGTH) : value;
    }
}
