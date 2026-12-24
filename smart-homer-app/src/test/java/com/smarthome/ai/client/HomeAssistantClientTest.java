package com.smarthome.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.config.HomeAssistantProperties;
import com.smarthome.ai.dto.ha.HomeAssistantState;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HomeAssistantClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private MockWebServer server;
    private HomeAssistantProperties properties;
    private HomeAssistantClient client;

    @BeforeEach
    void setUp() throws IOException {
        server = new MockWebServer();
        server.start();

        properties = new HomeAssistantProperties();
        properties.setBaseUrl(server.url("/").toString());
        properties.setToken("ha-token");

        client = new HomeAssistantClient(
                new OkHttpClient.Builder()
                        .connectTimeout(Duration.ofSeconds(1))
                        .readTimeout(Duration.ofSeconds(2))
                        .build(),
                objectMapper,
                properties);
    }

    @AfterEach
    void tearDown() throws IOException {
        server.shutdown();
    }

    @Test
    void shouldGetAndParseStates() throws Exception {
        server.enqueue(jsonResponse("""
                [{"entity_id":"light.living","state":"on","attributes":{"friendly_name":"客厅主灯"}},
                 {"entity_id":"switch.tv","state":"off","attributes":{"friendly_name":"电视插座"}}]
                """));

        List<HomeAssistantState> states = client.getStates();

        assertThat(states).hasSize(2);
        assertThat(states.get(0).entityId()).isEqualTo("light.living");
        assertThat(states.get(0).friendlyName()).isEqualTo("客厅主灯");
        assertThat(states.get(1).state()).isEqualTo("off");

        RecordedRequest request = server.takeRequest();
        assertThat(request.getPath()).isEqualTo("/api/states");
        assertThat(request.getHeader("Authorization")).isEqualTo("Bearer ha-token");
    }

    @Test
    void shouldCallServiceWithPayload() throws Exception {
        server.enqueue(jsonResponse("[]"));

        client.callService("light", "turn_on",
                Map.of("entity_id", "light.living", "brightness_pct", 70));

        RecordedRequest request = server.takeRequest();
        assertThat(request.getMethod()).isEqualTo("POST");
        assertThat(request.getPath()).isEqualTo("/api/services/light/turn_on");
        assertThat(request.getHeader("Authorization")).isEqualTo("Bearer ha-token");

        JsonNode body = objectMapper.readTree(request.getBody().readUtf8());
        assertThat(body.get("entity_id").asText()).isEqualTo("light.living");
        assertThat(body.get("brightness_pct").asInt()).isEqualTo(70);
    }

    @Test
    void shouldConvertHttpErrorToBusinessException() {
        server.enqueue(new MockResponse().setResponseCode(500).setBody("{\"message\":\"boom\"}"));

        assertThatThrownBy(client::getStates)
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("500");
    }

    @Test
    void shouldFailBeforeRequestWhenTokenMissing() {
        properties.setToken("");

        assertThatThrownBy(client::getStates)
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("token");
        assertThat(server.getRequestCount()).isZero();
    }

    private MockResponse jsonResponse(String body) {
        return new MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody(body);
    }
}
