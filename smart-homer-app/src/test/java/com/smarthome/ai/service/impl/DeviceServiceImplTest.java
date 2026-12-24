package com.smarthome.ai.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.smarthome.ai.client.HomeAssistantClient;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.dto.ha.HomeAssistantState;
import com.smarthome.ai.dto.resp.device.DeviceView;
import com.smarthome.ai.entity.device.Device;
import com.smarthome.ai.mapper.device.DeviceMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.smarthome.ai.service.impl.device.DeviceServiceImpl;

class DeviceServiceImplTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private HomeAssistantClient homeAssistantClient;
    private DeviceMapper deviceMapper;
    private DeviceServiceImpl deviceService;

    @BeforeEach
    void setUp() {
        homeAssistantClient = mock(HomeAssistantClient.class);
        deviceMapper = mock(DeviceMapper.class);
        deviceService = new DeviceServiceImpl(homeAssistantClient, deviceMapper, objectMapper);

        when(deviceMapper.selectList(any())).thenReturn(List.of());
        when(homeAssistantClient.getStates()).thenReturn(List.of(
                state("light.living_ceiling", "客厅主灯", "color_temp"),
                state("light.bedroom", "卧室灯", "brightness"),
                state("switch.tv", "电视插座")));
    }

    @Test
    void shouldResolveByExactFriendlyName() {
        HomeAssistantState state = deviceService.resolveDevice("客厅主灯", "light");

        assertThat(state.entityId()).isEqualTo("light.living_ceiling");
    }

    @Test
    void shouldResolveByFuzzyName() {
        HomeAssistantState state = deviceService.resolveDevice("客厅", "light");

        assertThat(state.entityId()).isEqualTo("light.living_ceiling");
    }

    @Test
    void shouldResolveByDeviceTableAlias() {
        Device device = new Device();
        device.setEntityId("light.192_168_132_19");
        device.setFriendlyName("客厅灯");
        device.setDomain("light");
        device.setAliases("客厅灯,客厅主灯,主灯");
        device.setCapabilities("{\"supported_color_modes\":[\"brightness\"]}");
        device.setEnabled(1);
        when(deviceMapper.selectList(any())).thenReturn(List.of(device));

        HomeAssistantState state = deviceService.resolveDevice("客厅主灯", "light");

        assertThat(state.entityId()).isEqualTo("light.192_168_132_19");
        assertThat(state.attributes().get("supported_color_modes").get(0).asText())
                .isEqualTo("brightness");
        verify(homeAssistantClient, never()).getStates();
    }

    @Test
    void shouldRejectAmbiguousName() {
        assertThatThrownBy(() -> deviceService.resolveDevice("灯", "light"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("找到多台");
    }

    @Test
    void shouldRejectUnknownDevice() {
        assertThatThrownBy(() -> deviceService.resolveDevice("阳台灯", "light"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("没有找到");
    }

    @Test
    void shouldFilterByDomain() {
        assertThatThrownBy(() -> deviceService.resolveDevice("电视插座", "light"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("没有找到");
    }

    @Test
    void shouldIncludeUnsyncedHaDevicesInContext() {
        when(deviceMapper.selectList(any())).thenReturn(List.of());
        when(homeAssistantClient.getStates()).thenReturn(List.of(
                state("light.new", "新灯", "brightness")));

        String context = deviceService.buildDeviceContext();

        assertThat(context).contains("新灯").contains("尚未同步").contains("on");
    }

    @Test
    void shouldBuildDeviceContextWithLiveState() {
        Device device = new Device();
        device.setEntityId("light.192_168_183_208");
        device.setFriendlyName("宿舍1");
        device.setDomain("light");
        device.setRoom("宿舍");
        device.setAliases("宿舍1,宿舍灯");
        device.setEnabled(1);
        when(deviceMapper.selectList(any())).thenReturn(List.of(device));
        when(homeAssistantClient.getStates()).thenReturn(List.of(
                new HomeAssistantState("light.192_168_183_208", "on", null)));

        String context = deviceService.buildDeviceContext();

        assertThat(context).contains("宿舍1").contains("宿舍").contains("on")
                .contains("不要编造");
    }

    @Test
    void shouldListDevicesWithOnlineState() {
        Device device = new Device();
        device.setId(1L);
        device.setUserId(1L);
        device.setEntityId("light.dorm");
        device.setFriendlyName("宿舍1");
        device.setDomain("light");
        device.setRoom("宿舍");
        device.setAliases("宿舍灯");
        device.setEnabled(1);
        device.setAvailable(1);
        when(deviceMapper.selectList(any())).thenReturn(List.of(device));
        when(homeAssistantClient.getStates()).thenReturn(List.of(
                state("light.dorm", "宿舍1", "brightness")));

        List<DeviceView> views = deviceService.listDevices();

        assertThat(views).hasSize(1);
        assertThat(views.get(0).synced()).isTrue();
        assertThat(views.get(0).online()).isTrue();
        assertThat(views.get(0).state()).isEqualTo("on");
    }

    @Test
    void shouldListUnsyncedHaDeviceAndMarkOffline() {
        when(deviceMapper.selectList(any())).thenReturn(List.of());
        ObjectNode attributes = objectMapper.createObjectNode();
        attributes.put("friendly_name", "新灯");
        when(homeAssistantClient.getStates()).thenReturn(List.of(
                new HomeAssistantState("light.new", "unavailable", attributes)));

        List<DeviceView> views = deviceService.listDevices();

        assertThat(views).hasSize(1);
        assertThat(views.get(0).synced()).isFalse();
        assertThat(views.get(0).online()).isFalse();
        assertThat(views.get(0).state()).isEqualTo("unavailable");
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
