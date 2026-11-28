package com.smarthome.ai.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.config.LlmConfigService;
import com.smarthome.ai.config.LlmHealthTracker;
import com.smarthome.ai.config.LlmProperties;
import com.smarthome.ai.config.LlmSettings;
import com.smarthome.ai.dto.llm.LlmChatResult;
import com.smarthome.ai.dto.llm.LlmMessage;
import com.smarthome.ai.dto.llm.LlmTool;
import com.smarthome.ai.dto.llm.LlmToolCall;
import com.smarthome.ai.dto.llm.LlmUsage;
import com.smarthome.ai.prompt.SystemPromptLoader;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.BufferedSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * OpenAI 兼容大模型调用封装（DeepSeek / Ollama 等）：
 * 只负责传输与协议解析，不做业务判断
 */
@Component
public class DeepSeekClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(DeepSeekClient.class);

    private static final MediaType JSON_MEDIA_TYPE = MediaType.get("application/json; charset=utf-8");
    private static final String CHAT_COMPLETIONS_PATH = "/chat/completions";
    private static final int MAX_ATTEMPTS = 3;
    private static final long BACKOFF_BASE_MILLIS = 500L;
    private static final int MAX_ERROR_BODY_LENGTH = 500;

    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final LlmConfigService llmConfigService;
    private final LlmHealthTracker healthTracker;
    private final LlmProperties llmProperties;
    private final SystemPromptLoader systemPromptLoader;

    public DeepSeekClient(@Qualifier("deepSeekHttpClient") OkHttpClient httpClient,
                          ObjectMapper objectMapper,
                          LlmConfigService llmConfigService,
                          LlmHealthTracker healthTracker,
                          LlmProperties llmProperties,
                          SystemPromptLoader systemPromptLoader) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.llmConfigService = llmConfigService;
        this.healthTracker = healthTracker;
        this.llmProperties = llmProperties;
        this.systemPromptLoader = systemPromptLoader;
    }

    @Override
    public LlmChatResult chat(List<LlmMessage> messages, List<LlmTool> tools) {
        return chat(messages, tools, null);
    }

    @Override
    public LlmChatResult chat(List<LlmMessage> messages, List<LlmTool> tools, Double temperature) {
        return doChat(messages, tools, temperature, true);
    }

    @Override
    public LlmChatResult chatRaw(List<LlmMessage> messages, Double temperature) {
        return doChat(messages, null, temperature, false);
    }

    private LlmChatResult doChat(List<LlmMessage> messages,
                                 List<LlmTool> tools,
                                 Double temperature,
                                 boolean includeSystemPrompt) {
        if (messages == null || messages.isEmpty()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "对话消息不能为空");
        }

        List<LlmSettings> candidates = orderedCandidates();
        BusinessException lastError = null;

        for (int i = 0; i < candidates.size(); i++) {
            LlmSettings settings = candidates.get(i);
            boolean hasNext = i < candidates.size() - 1;
            // 有备用 provider 时每个只试 1 次，尽快切换；只有一个 provider 时才反复重试
            int attempts = candidates.size() == 1 ? MAX_ATTEMPTS : 1;
            try {
                LlmChatResult result = chatWithProvider(
                        messages, tools, settings, attempts, temperature, includeSystemPrompt);
                healthTracker.recordSuccess(settings.provider());
                llmConfigService.recordEffective(settings);
                return result;
            } catch (BusinessException e) {
                lastError = e;
                healthTracker.recordFailure(settings.provider());
                if (hasNext) {
                    log.warn("provider {} 调用失败，自动切换到下一个 provider: {}",
                            settings.provider(), e.getMessage());
                }
            }
        }

        throw lastError != null ? lastError
                : new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "大模型服务暂不可用，请稍后重试");
    }

    @Override
    public LlmChatResult chatStream(List<LlmMessage> messages, List<LlmTool> tools, Consumer<String> onDelta) {
        if (messages == null || messages.isEmpty()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "对话消息不能为空");
        }
        if (onDelta == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "流式回调不能为空");
        }

        List<LlmSettings> candidates = orderedCandidates();
        BusinessException lastError = null;

        for (int i = 0; i < candidates.size(); i++) {
            LlmSettings settings = candidates.get(i);
            boolean hasNext = i < candidates.size() - 1;
            int attempts = candidates.size() == 1 ? MAX_ATTEMPTS : 1;
            AtomicBoolean emitted = new AtomicBoolean(false);
            try {
                LlmChatResult result = streamWithProvider(
                        messages, tools, settings, attempts, emitted, onDelta);
                healthTracker.recordSuccess(settings.provider());
                llmConfigService.recordEffective(settings);
                return result;
            } catch (BusinessException e) {
                lastError = e;
                healthTracker.recordFailure(settings.provider());
                if (emitted.get()) {
                    // 已经向用户输出过内容，再切换会出现重复文字
                    throw e;
                }
                if (hasNext) {
                    log.warn("provider {} 流式调用失败，自动切换到下一个 provider: {}",
                            settings.provider(), e.getMessage());
                }
            }
        }

        throw lastError != null ? lastError
                : new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "大模型服务暂不可用，请稍后重试");
    }

    private LlmChatResult streamWithProvider(List<LlmMessage> messages,
                                             List<LlmTool> tools,
                                             LlmSettings settings,
                                             int maxAttempts,
                                             AtomicBoolean emitted,
                                             Consumer<String> onDelta) {
        requireApiKey(settings);

        List<LlmMessage> requestMessages = new ArrayList<>(messages.size() + 1);
        requestMessages.add(LlmMessage.system(systemPromptLoader.getSystemPrompt()));
        requestMessages.addAll(messages);

        DeepSeekRequest payload = new DeepSeekRequest(
                settings.model(),
                requestMessages,
                tools == null || tools.isEmpty() ? null : tools,
                true,
                streamOptions(settings),
                null);
        Request request = buildRequest(payload, settings);

        int toolCount = tools == null ? 0 : tools.size();
        log.info("流式调用大模型: provider={}, model={}, messageCount={}, toolCount={}",
                settings.provider(), settings.model(), requestMessages.size(), toolCount);

        long startNanos = System.nanoTime();
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try (Response response = httpClient.newCall(request).execute()) {
                if (response.isSuccessful()) {
                    return readStream(response, settings, emitted, onDelta, startNanos);
                }
                String errorBody = readBody(response);
                if (isRetryable(response.code()) && attempt < maxAttempts && !emitted.get()) {
                    log.warn("流式大模型返回可重试状态: provider={}, status={}, attempt={}, body={}",
                            settings.provider(), response.code(), attempt, abbreviate(errorBody));
                    backoff(attempt);
                    continue;
                }
                log.error("流式大模型调用失败: provider={}, status={}, body={}",
                        settings.provider(), response.code(), abbreviate(errorBody));
                throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE,
                        "大模型服务调用失败（HTTP " + response.code() + "）");
            } catch (IOException e) {
                if (attempt < maxAttempts && !emitted.get()) {
                    log.warn("流式大模型网络异常，准备重试: provider={}, attempt={}, error={}",
                            settings.provider(), attempt, e.toString());
                    backoff(attempt);
                    continue;
                }
                log.error("流式大模型调用异常: provider={}", settings.provider(), e);
                throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE,
                        "大模型服务暂不可用，请稍后重试", e);
            }
        }
        throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "大模型服务暂不可用，请稍后重试");
    }

    private LlmChatResult readStream(Response response,
                                     LlmSettings settings,
                                     AtomicBoolean emitted,
                                     Consumer<String> onDelta,
                                     long startNanos) throws IOException {
        StringBuilder content = new StringBuilder();
        Map<Integer, ToolCallAccumulator> toolCalls = new TreeMap<>();
        LlmUsage usage = null;
        String finishReason = null;

        if (response.body() == null) {
            throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "大模型流式响应为空");
        }

        BufferedSource source = response.body().source();
        String line;
        while ((line = source.readUtf8Line()) != null) {
            if (!line.startsWith("data:")) {
                continue;
            }
            String data = line.substring(5).trim();
            if (data.isEmpty()) {
                continue;
            }
            if ("[DONE]".equals(data)) {
                break;
            }

            StreamChunk chunk = parseChunk(data);
            if (chunk == null) {
                continue;
            }
            if (chunk.usage() != null) {
                usage = chunk.usage();
            }
            if (chunk.choices() == null || chunk.choices().isEmpty()) {
                continue;
            }

            StreamChoice choice = chunk.choices().get(0);
            if (StringUtils.hasText(choice.finishReason())) {
                finishReason = choice.finishReason();
            }
            StreamDelta delta = choice.delta();
            if (delta == null) {
                continue;
            }

            if (StringUtils.hasText(delta.content())) {
                emitted.set(true);
                content.append(delta.content());
                onDelta.accept(delta.content());
            }
            if (delta.toolCalls() != null) {
                for (StreamToolCall call : delta.toolCalls()) {
                    int index = call.index() == null ? toolCalls.size() : call.index();
                    toolCalls.computeIfAbsent(index, key -> new ToolCallAccumulator()).append(call);
                }
            }
        }

        List<LlmToolCall> calls = toolCalls.values().stream()
                .filter(ToolCallAccumulator::isComplete)
                .map(ToolCallAccumulator::build)
                .toList();

        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000;
        log.info("流式大模型返回: provider={}, model={}, finishReason={}, usage={}, "
                        + "elapsedMs={}, chars={}, toolCalls={}",
                settings.provider(), settings.model(), finishReason, usage, elapsedMs,
                content.length(), calls.size());

        return new LlmChatResult(content.toString(), calls.isEmpty() ? null : calls, finishReason, usage);
    }

    private StreamChunk parseChunk(String data) {
        try {
            return objectMapper.readValue(data, StreamChunk.class);
        } catch (JsonProcessingException e) {
            log.warn("忽略无法解析的流式分片: {}", abbreviate(data));
            return null;
        }
    }

    private StreamOptions streamOptions(LlmSettings settings) {
        // DeepSeek 支持在流式响应末尾返回 usage；Ollama 不发这个字段
        return "deepseek".equalsIgnoreCase(settings.provider())
                ? new StreamOptions(true) : null;
    }

    private static final class ToolCallAccumulator {

        private String id;
        private String type = LlmToolCall.TYPE_FUNCTION;
        private String name;
        private final StringBuilder arguments = new StringBuilder();

        void append(StreamToolCall call) {
            if (StringUtils.hasText(call.id())) {
                id = call.id();
            }
            if (StringUtils.hasText(call.type())) {
                type = call.type();
            }
            if (call.function() != null) {
                if (StringUtils.hasText(call.function().name())) {
                    name = call.function().name();
                }
                if (call.function().arguments() != null) {
                    arguments.append(call.function().arguments());
                }
            }
        }

        boolean isComplete() {
            return StringUtils.hasText(id) && StringUtils.hasText(name);
        }

        LlmToolCall build() {
            return new LlmToolCall(id, type,
                    new LlmToolCall.Function(name, arguments.toString()));
        }
    }

    /**
     * 可用 provider 优先，处于冷却期的 provider 排到最后作为兜底。
     */
    private List<LlmSettings> orderedCandidates() {
        List<LlmSettings> candidates = llmConfigService.candidates();
        if (!llmProperties.isFailoverEnabled() || candidates.size() <= 1) {
            return List.of(candidates.get(0));
        }

        List<LlmSettings> available = new ArrayList<>(candidates.size());
        List<LlmSettings> coolingDown = new ArrayList<>(candidates.size());
        for (LlmSettings settings : candidates) {
            if (healthTracker.isAvailable(settings.provider())) {
                available.add(settings);
            } else {
                coolingDown.add(settings);
            }
        }
        available.addAll(coolingDown);
        return available;
    }

    private LlmChatResult chatWithProvider(List<LlmMessage> messages,
                                           List<LlmTool> tools,
                                           LlmSettings settings,
                                           int maxAttempts,
                                           Double temperature,
                                           boolean includeSystemPrompt) {
        requireApiKey(settings);

        List<LlmMessage> requestMessages = new ArrayList<>(messages.size() + 1);
        if (includeSystemPrompt) {
            requestMessages.add(LlmMessage.system(systemPromptLoader.getSystemPrompt()));
        }
        requestMessages.addAll(messages);

        DeepSeekRequest payload = new DeepSeekRequest(
                settings.model(),
                requestMessages,
                tools == null || tools.isEmpty() ? null : tools,
                false,
                null,
                temperature);
        Request request = buildRequest(payload, settings);

        int toolCount = tools == null ? 0 : tools.size();
        log.info("调用大模型: provider={}, model={}, messageCount={}, toolCount={}",
                settings.provider(), settings.model(), requestMessages.size(), toolCount);

        long startNanos = System.nanoTime();
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try (Response response = httpClient.newCall(request).execute()) {
                if (response.isSuccessful()) {
                    return parseResponse(response, startNanos);
                }
                String errorBody = readBody(response);
                if (isRetryable(response.code()) && attempt < maxAttempts) {
                    log.warn("大模型返回可重试状态: provider={}, status={}, attempt={}, body={}",
                            settings.provider(), response.code(), attempt, abbreviate(errorBody));
                    backoff(attempt);
                    continue;
                }
                log.error("大模型调用失败: provider={}, status={}, body={}",
                        settings.provider(), response.code(), abbreviate(errorBody));
                throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE,
                        "大模型服务调用失败（HTTP " + response.code() + "）");
            } catch (IOException e) {
                if (attempt < maxAttempts) {
                    log.warn("大模型网络异常，准备重试: provider={}, attempt={}, error={}",
                            settings.provider(), attempt, e.toString());
                    backoff(attempt);
                    continue;
                }
                log.error("大模型调用异常，重试次数已用尽: provider={}", settings.provider(), e);
                throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE,
                        "大模型服务暂不可用，请稍后重试", e);
            }
        }
        throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "大模型服务暂不可用，请稍后重试");
    }

    private void requireApiKey(LlmSettings settings) {
        if (!StringUtils.hasText(settings.apiKey())) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR,
                    "provider " + settings.provider() + " 的 API Key 未配置");
        }
    }

    private Request buildRequest(DeepSeekRequest payload, LlmSettings settings) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            return new Request.Builder()
                    .url(buildUrl(settings))
                    .header("Authorization", "Bearer " + settings.apiKey())
                    .header("Accept", "application/json")
                    .post(RequestBody.create(json, JSON_MEDIA_TYPE))
                    .build();
        } catch (JsonProcessingException e) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "构造大模型请求失败", e);
        }
    }

    private HttpUrl buildUrl(LlmSettings settings) {
        String baseUrl = settings.baseUrl();
        if (!StringUtils.hasText(baseUrl)) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "大模型 base-url 未配置");
        }
        String normalized = baseUrl.endsWith("/")
                ? baseUrl.substring(0, baseUrl.length() - 1)
                : baseUrl;
        HttpUrl url = HttpUrl.parse(normalized + CHAT_COMPLETIONS_PATH);
        if (url == null) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "DeepSeek base-url 格式错误");
        }
        return url;
    }

    private LlmChatResult parseResponse(Response response, long startNanos) throws IOException {
        String body = readBody(response);
        DeepSeekResponse parsed;
        try {
            parsed = objectMapper.readValue(body, DeepSeekResponse.class);
        } catch (JsonProcessingException e) {
            log.error("大模型响应解析失败: body={}", abbreviate(body), e);
            throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "大模型响应格式异常", e);
        }

        if (parsed.choices() == null || parsed.choices().isEmpty() || parsed.choices().get(0).message() == null) {
            log.error("大模型响应缺少 choices: body={}", abbreviate(body));
            throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "大模型响应格式异常");
        }

        Choice choice = parsed.choices().get(0);
        LlmMessage message = choice.message();
        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000;
        log.info("大模型返回: id={}, finishReason={}, elapsedMs={}, usage={}",
                parsed.id(), choice.finishReason(), elapsedMs, parsed.usage());

        return new LlmChatResult(message.content(), message.toolCalls(), choice.finishReason(), parsed.usage());
    }

    private String readBody(Response response) throws IOException {
        return response.body() == null ? "" : response.body().string();
    }

    private boolean isRetryable(int statusCode) {
        return statusCode == 408 || statusCode == 429
                || statusCode == 500 || statusCode == 502 || statusCode == 503 || statusCode == 504;
    }

    private void backoff(int attempt) {
        try {
            Thread.sleep(BACKOFF_BASE_MILLIS * attempt);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "大模型调用被中断", e);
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

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record DeepSeekRequest(String model,
                                   List<LlmMessage> messages,
                                   List<LlmTool> tools,
                                   boolean stream,
                                   @JsonProperty("stream_options") StreamOptions streamOptions,
                                   Double temperature) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record StreamOptions(@JsonProperty("include_usage") boolean includeUsage) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record DeepSeekResponse(String id, List<Choice> choices, LlmUsage usage) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Choice(LlmMessage message, @JsonProperty("finish_reason") String finishReason) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record StreamChunk(String id, List<StreamChoice> choices, LlmUsage usage) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record StreamChoice(StreamDelta delta,
                                @JsonProperty("finish_reason") String finishReason) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record StreamDelta(String content,
                               @JsonProperty("tool_calls") List<StreamToolCall> toolCalls) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record StreamToolCall(Integer index, String id, String type, StreamFunction function) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record StreamFunction(String name, String arguments) {
    }
}
