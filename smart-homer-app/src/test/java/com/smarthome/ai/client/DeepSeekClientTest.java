package com.smarthome.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.config.LlmConfigService;
import com.smarthome.ai.config.LlmHealthTracker;
import com.smarthome.ai.config.LlmProperties;
import com.smarthome.ai.dto.llm.LlmChatResult;
import com.smarthome.ai.dto.llm.LlmMessage;
import com.smarthome.ai.dto.llm.LlmTool;
import com.smarthome.ai.dto.llm.LlmToolCall;
import com.smarthome.ai.prompt.SystemPromptLoader;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeepSeekClientTest {

    private static final String SUCCESS_BODY = """
            {"id":"resp-1","choices":[{"message":{"role":"assistant","content":"你好"},"finish_reason":"stop"}],
             "usage":{"prompt_tokens":10,"completion_tokens":2,"total_tokens":12}}
            """;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private MockWebServer server;
    private LlmProperties llmProperties;
    private LlmHealthTracker healthTracker;
    private DeepSeekClient client;

    @BeforeEach
    void setUp() throws IOException {
        server = new MockWebServer();
        server.start();

        llmProperties = llmProperties("test-key");
        healthTracker = new LlmHealthTracker(llmProperties);
        client = new DeepSeekClient(buildHttpClient(), objectMapper,
                new LlmConfigService(llmProperties, healthTracker), healthTracker, llmProperties,
                new SystemPromptLoader(new DefaultResourceLoader()));
    }

    @AfterEach
    void tearDown() throws IOException {
        server.shutdown();
    }

    @Test
    void shouldSendSystemPromptAndUserMessage() throws Exception {
        server.enqueue(jsonResponse(SUCCESS_BODY));

        LlmChatResult result = client.chat(List.of(LlmMessage.user("你好")), List.of());

        assertThat(result.content()).isEqualTo("你好");
        assertThat(result.finishReason()).isEqualTo("stop");
        assertThat(result.usage().totalTokens()).isEqualTo(12);

        RecordedRequest recorded = server.takeRequest();
        assertThat(recorded.getPath()).isEqualTo("/chat/completions");
        assertThat(recorded.getHeader("Authorization")).isEqualTo("Bearer test-key");

        JsonNode body = objectMapper.readTree(recorded.getBody().readUtf8());
        assertThat(body.get("model").asText()).isEqualTo("deepseek-chat");
        assertThat(body.get("stream").asBoolean()).isFalse();
        assertThat(body.get("messages")).hasSize(2);
        assertThat(body.get("messages").get(0).get("role").asText()).isEqualTo("system");
        assertThat(body.get("messages").get(0).get("content").asText()).isNotBlank();
        assertThat(body.get("messages").get(1).get("role").asText()).isEqualTo("user");
        assertThat(body.get("messages").get(1).get("content").asText()).isEqualTo("你好");
        assertThat(body.has("tools")).isFalse();
    }

    @Test
    void shouldSerializeToolDefinitions() throws Exception {
        server.enqueue(jsonResponse(SUCCESS_BODY));
        LlmTool tool = LlmTool.function("control_light", "控制灯光",
                objectMapper.createObjectNode().put("type", "object"));

        client.chat(List.of(LlmMessage.user("开灯")), List.of(tool));

        JsonNode body = objectMapper.readTree(server.takeRequest().getBody().readUtf8());
        JsonNode function = body.get("tools").get(0).get("function");
        assertThat(body.get("tools").get(0).get("type").asText()).isEqualTo("function");
        assertThat(function.get("name").asText()).isEqualTo("control_light");
        assertThat(function.get("description").asText()).isEqualTo("控制灯光");
        assertThat(function.get("parameters").get("type").asText()).isEqualTo("object");
    }

    @Test
    void shouldRetryOnServerErrorAndSucceed() {
        server.enqueue(new MockResponse().setResponseCode(500).setBody("{}"));
        server.enqueue(new MockResponse().setResponseCode(503).setBody("{}"));
        server.enqueue(jsonResponse(SUCCESS_BODY));

        LlmChatResult result = client.chat(List.of(LlmMessage.user("hi")), null);

        assertThat(result.content()).isEqualTo("你好");
        assertThat(server.getRequestCount()).isEqualTo(3);
    }

    @Test
    void shouldNotRetryOnClientError() {
        server.enqueue(new MockResponse().setResponseCode(401).setBody("{\"error\":{\"message\":\"invalid key\"}}"));

        assertThatThrownBy(() -> client.chat(List.of(LlmMessage.user("hi")), null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("401");
        assertThat(server.getRequestCount()).isEqualTo(1);
    }

    @Test
    void shouldFailFastWhenApiKeyMissing() {
        LlmProperties noKeyProperties = llmProperties("");
        LlmHealthTracker noKeyHealth = new LlmHealthTracker(noKeyProperties);
        DeepSeekClient noKeyClient = new DeepSeekClient(buildHttpClient(), objectMapper,
                new LlmConfigService(noKeyProperties, noKeyHealth), noKeyHealth, noKeyProperties,
                new SystemPromptLoader(new DefaultResourceLoader()));

        assertThatThrownBy(() -> noKeyClient.chat(List.of(LlmMessage.user("hi")), null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("API Key");
        assertThat(server.getRequestCount()).isZero();
    }

    @Test
    void shouldStreamContentDeltas() throws Exception {
        String body = """
                data: {"id":"s1","choices":[{"delta":{"content":"你"},"finish_reason":null}]}

                data: {"id":"s1","choices":[{"delta":{"content":"好"},"finish_reason":"stop"}]}

                data: [DONE]

                """;
        server.enqueue(new MockResponse()
                .setHeader("Content-Type", "text/event-stream")
                .setBody(body));

        List<String> deltas = new ArrayList<>();
        LlmChatResult result = client.chatStream(
                List.of(LlmMessage.user("hi")), List.of(), deltas::add);

        assertThat(deltas).containsExactly("你", "好");
        assertThat(result.content()).isEqualTo("你好");
        assertThat(result.finishReason()).isEqualTo("stop");
        assertThat(result.hasToolCalls()).isFalse();

        JsonNode requestBody = objectMapper.readTree(server.takeRequest().getBody().readUtf8());
        assertThat(requestBody.get("stream").asBoolean()).isTrue();
    }

    @Test
    void shouldAccumulateFragmentedToolCalls() {
        String body = """
                data: {"id":"s2","choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_1","type":"function","function":{"name":"control_light","arguments":"{\\"device"}}]},"finish_reason":null}]}

                data: {"id":"s2","choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"Name\\":\\"客厅灯\\",\\"action\\":\\"on\\"}"}}]},"finish_reason":"tool_calls"}]}

                data: [DONE]

                """;
        server.enqueue(new MockResponse()
                .setHeader("Content-Type", "text/event-stream")
                .setBody(body));

        List<String> deltas = new ArrayList<>();
        LlmChatResult result = client.chatStream(
                List.of(LlmMessage.user("开灯")), List.of(), deltas::add);

        assertThat(deltas).isEmpty();
        assertThat(result.hasToolCalls()).isTrue();
        LlmToolCall call = result.toolCalls().get(0);
        assertThat(call.id()).isEqualTo("call_1");
        assertThat(call.function().name()).isEqualTo("control_light");
        assertThat(call.function().arguments())
                .isEqualTo("{\"deviceName\":\"客厅灯\",\"action\":\"on\"}");
    }

    @Test
    void shouldFailoverToNextProviderWhenActiveFails() throws Exception {
        MockWebServer deadServer = new MockWebServer();
        deadServer.start();
        try {
            deadServer.enqueue(new MockResponse().setResponseCode(500).setBody("{}"));
            deadServer.enqueue(new MockResponse().setResponseCode(500).setBody("{}"));

            LlmProperties.Provider primary = provider(
                    deadServer.url("/").toString(), "dead-key", "dead-model");
            LlmProperties.Provider backup = provider(
                    server.url("/").toString(), "backup-key", "backup-model");

            Map<String, LlmProperties.Provider> providers = new LinkedHashMap<>();
            providers.put("primary", primary);
            providers.put("backup", backup);

            LlmProperties properties = new LlmProperties();
            properties.setActive("primary");
            properties.setProviders(providers);
            LlmHealthTracker health = new LlmHealthTracker(properties);
            DeepSeekClient failoverClient = new DeepSeekClient(buildHttpClient(), objectMapper,
                    new LlmConfigService(properties, health), health, properties,
                    new SystemPromptLoader(new DefaultResourceLoader()));

            server.enqueue(jsonResponse(SUCCESS_BODY));
            LlmChatResult result = failoverClient.chat(List.of(LlmMessage.user("hi")), null);

            assertThat(result.content()).isEqualTo("你好");
            assertThat(deadServer.getRequestCount()).isEqualTo(1);
            assertThat(server.getRequestCount()).isEqualTo(1);
            assertThat(objectMapper.readTree(server.takeRequest().getBody().readUtf8())
                    .get("model").asText()).isEqualTo("backup-model");

            // 故障 provider 进入冷却期后，下一次请求直接走备用，不再撞它
            server.enqueue(jsonResponse(SUCCESS_BODY));
            failoverClient.chat(List.of(LlmMessage.user("hi")), null);
            assertThat(deadServer.getRequestCount()).isEqualTo(1);
        } finally {
            deadServer.shutdown();
        }
    }

    private LlmProperties llmProperties(String apiKey) {
        LlmProperties properties = new LlmProperties();
        properties.setActive("test");
        properties.setProviders(Map.of("test", provider(
                server.url("/").toString(), apiKey, "deepseek-chat")));
        return properties;
    }

    private LlmProperties.Provider provider(String baseUrl, String apiKey, String model) {
        LlmProperties.Provider provider = new LlmProperties.Provider();
        provider.setBaseUrl(baseUrl);
        provider.setApiKey(apiKey);
        provider.setModel(model);
        return provider;
    }

    private OkHttpClient buildHttpClient() {
        return new OkHttpClient.Builder()
                .connectTimeout(Duration.ofSeconds(1))
                .readTimeout(Duration.ofSeconds(2))
                .build();
    }

    private MockResponse jsonResponse(String body) {
        return new MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody(body);
    }
}
