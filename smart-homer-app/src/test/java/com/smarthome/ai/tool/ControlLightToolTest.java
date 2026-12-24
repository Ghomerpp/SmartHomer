package com.smarthome.ai.tool;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.smarthome.ai.client.HomeAssistantClient;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.dto.ha.HomeAssistantState;
import com.smarthome.ai.service.device.DeviceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ControlLightToolTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private HomeAssistantClient homeAssistantClient;
    private DeviceService deviceService;
    private ControlLightTool tool;

    @BeforeEach
    void setUp() {
        homeAssistantClient = mock(HomeAssistantClient.class);
        deviceService = mock(DeviceService.class);
        tool = new ControlLightTool(homeAssistantClient, deviceService);
    }

    @Test
    void shouldTurnOnWithBrightness() {
        when(deviceService.resolveDevice("客厅主灯", "light"))
                .thenReturn(state("light.living", "客厅主灯", "color_temp"));

        ToolResult result = tool.execute(Map.of("device_name", "客厅主灯", "brightness", 70));

        assertThat(result.success()).isTrue();
        assertThat(result.message()).contains("70%");

        Map<String, Object> payload = capturePayload();
        assertThat(payload)
                .containsEntry("entity_id", "light.living")
                .containsEntry("brightness_pct", 70)
                .doesNotContainKey("color_temp_kelvin");
        verify(homeAssistantClient).callService(eq("light"), eq("turn_on"), any());
    }

    @Test
    void shouldTurnOnWithColorTemp() {
        when(deviceService.resolveDevice("客厅主灯", "light"))
                .thenReturn(state("light.living", "客厅主灯", "color_temp"));

        ToolResult result = tool.execute(Map.of("device_name", "客厅主灯", "color_temp", 3000));

        assertThat(result.success()).isTrue();
        assertThat(result.message()).contains("3000K");

        Map<String, Object> payload = capturePayload();
        assertThat(payload).containsEntry("color_temp_kelvin", 3000);
    }

    @Test
    void shouldTurnOff() {
        when(deviceService.resolveDevice("客厅主灯", "light"))
                .thenReturn(state("light.living", "客厅主灯", "color_temp"));

        ToolResult result = tool.execute(Map.of("device_name", "客厅主灯", "power", "off"));

        assertThat(result.success()).isTrue();
        assertThat(result.message()).isEqualTo("已关闭客厅主灯");

        Map<String, Object> payload = capturePayload();
        assertThat(payload).containsOnlyKeys("entity_id");
        verify(homeAssistantClient).callService(eq("light"), eq("turn_off"), any());
    }

    @Test
    void shouldRejectOutOfRangeBrightness() {
        ToolResult result = tool.execute(Map.of("device_name", "客厅主灯", "brightness", 150));

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("0-100");
        verifyNoInteractions(deviceService, homeAssistantClient);
    }

    @Test
    void shouldRejectOutOfRangeColorTemp() {
        ToolResult result = tool.execute(Map.of("device_name", "客厅主灯", "color_temp", 7000));

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("2700-6500");
        verifyNoInteractions(deviceService, homeAssistantClient);
    }

    @Test
    void shouldRejectUnsupportedColorTemp() {
        when(deviceService.resolveDevice("卧室灯", "light"))
                .thenReturn(state("light.bedroom", "卧室灯", "brightness"));

        ToolResult result = tool.execute(Map.of("device_name", "卧室灯", "color_temp", 3000));

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("不支持调节色温");
        verify(homeAssistantClient, never()).callService(any(), any(), any());
    }

    @Test
    void shouldRejectUnavailableDevice() {
        when(deviceService.resolveDevice("客厅灯", "light"))
                .thenReturn(state("light.living", "客厅灯", "brightness"));
        ObjectNode attributes = objectMapper.createObjectNode();
        attributes.put("friendly_name", "客厅灯");
        when(homeAssistantClient.getState("light.living"))
                .thenReturn(new HomeAssistantState("light.living", "unavailable", attributes));

        ToolResult result = tool.execute(Map.of("device_name", "客厅灯", "power", "off"));

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("不在线");
        verify(homeAssistantClient, never()).callService(any(), any(), any());
    }

    @Test
    void shouldRejectMissingDeviceName() {
        ToolResult result = tool.execute(Map.of());

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("哪盏灯");
        verifyNoInteractions(deviceService, homeAssistantClient);
    }

    @Test
    void shouldReturnFailureWhenDeviceAmbiguous() {
        when(deviceService.resolveDevice("灯", "light"))
                .thenThrow(new BusinessException(ResultCode.PARAM_ERROR,
                        "找到多台匹配「灯」的设备：客厅主灯、卧室灯，请说得更具体一些"));

        ToolResult result = tool.execute(Map.of("device_name", "灯", "power", "on"));

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("找到多台");
        verify(homeAssistantClient, never()).callService(any(), any(), any());
    }

    @Test
    void shouldRejectNonNumericBrightness() {
        ToolResult result = tool.execute(Map.of("device_name", "客厅主灯", "brightness", "很亮"));

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("必须是数字");
        verifyNoInteractions(deviceService, homeAssistantClient);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> capturePayload() {
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(homeAssistantClient).callService(any(), any(), captor.capture());
        return captor.getValue();
    }

    private HomeAssistantState state(String entityId, String friendlyName, String... colorModes) {
        ObjectNode attributes = objectMapper.createObjectNode();
        attributes.put("friendly_name", friendlyName);
        ArrayNode modes = attributes.putArray("supported_color_modes");
        for (String mode : colorModes) {
            modes.add(mode);
        }
        return new HomeAssistantState(entityId, "on", attributes);
    }
}
