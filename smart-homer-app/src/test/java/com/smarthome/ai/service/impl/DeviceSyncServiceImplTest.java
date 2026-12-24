package com.smarthome.ai.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.smarthome.ai.client.HomeAssistantClient;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.dto.ha.HomeAssistantState;
import com.smarthome.ai.dto.resp.device.DeviceSyncResult;
import com.smarthome.ai.entity.device.Device;
import com.smarthome.ai.mapper.device.DeviceMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.smarthome.ai.service.impl.device.DeviceSyncServiceImpl;

class DeviceSyncServiceImplTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private HomeAssistantClient homeAssistantClient;
    private DeviceMapper deviceMapper;
    private DeviceSyncServiceImpl syncService;

    @BeforeEach
    void setUp() {
        homeAssistantClient = mock(HomeAssistantClient.class);
        deviceMapper = mock(DeviceMapper.class);
        syncService = new DeviceSyncServiceImpl(homeAssistantClient, deviceMapper, objectMapper);
        when(deviceMapper.selectList(any())).thenReturn(List.of());
    }

    @Test
    void shouldInsertNewDevice() {
        when(homeAssistantClient.getStates()).thenReturn(List.of(
                state("light.dorm", "宿舍1", "on", "color_temp")));

        DeviceSyncResult result = syncService.sync();

        assertThat(result.added()).isEqualTo(1);
        assertThat(result.updated()).isZero();
        ArgumentCaptor<Device> captor = ArgumentCaptor.forClass(Device.class);
        verify(deviceMapper).insert(captor.capture());
        Device device = captor.getValue();
        assertThat(device.getEntityId()).isEqualTo("light.dorm");
        assertThat(device.getFriendlyName()).isEqualTo("宿舍1");
        assertThat(device.getAliases()).isEqualTo("宿舍1");
        assertThat(device.getAvailable()).isEqualTo(1);
        assertThat(device.getLastSeenAt()).isNotNull();
        assertThat(device.getCapabilities()).contains("supported_color_modes");
    }

    @Test
    void shouldUpdateExistingDeviceAndPreserveUserFields() {
        Device existing = device("light.dorm", "旧名字", "宿舍", "我的别名", 1, 1);
        when(deviceMapper.selectList(any())).thenReturn(List.of(existing));
        when(homeAssistantClient.getStates()).thenReturn(List.of(
                state("light.dorm", "宿舍1", "on", "brightness")));

        DeviceSyncResult result = syncService.sync();

        assertThat(result.updated()).isEqualTo(1);
        ArgumentCaptor<Device> captor = ArgumentCaptor.forClass(Device.class);
        verify(deviceMapper).updateById(captor.capture());
        Device updated = captor.getValue();
        assertThat(updated.getFriendlyName()).isEqualTo("宿舍1");
        assertThat(updated.getAliases()).isEqualTo("我的别名");
        assertThat(updated.getRoom()).isEqualTo("宿舍");
        assertThat(updated.getAvailable()).isEqualTo(1);
    }

    @Test
    void shouldMarkMissingDeviceUnavailable() {
        Device existing = device("light.old", "旧灯", "客厅", "旧灯", 1, 1);
        when(deviceMapper.selectList(any())).thenReturn(List.of(existing));
        when(homeAssistantClient.getStates()).thenReturn(List.of(
                state("light.new", "新灯", "on", "brightness")));

        DeviceSyncResult result = syncService.sync();

        assertThat(result.added()).isEqualTo(1);
        assertThat(result.unavailable()).isEqualTo(1);
        ArgumentCaptor<Device> captor = ArgumentCaptor.forClass(Device.class);
        verify(deviceMapper).updateById(captor.capture());
        assertThat(captor.getValue().getEntityId()).isEqualTo("light.old");
        assertThat(captor.getValue().getAvailable()).isZero();
    }

    @Test
    void shouldFilterNonControllableDomains() {
        when(homeAssistantClient.getStates()).thenReturn(List.of(
                state("light.dorm", "宿舍1", "on", "brightness"),
                state("sensor.temp", "温度", "25")));

        DeviceSyncResult result = syncService.sync();

        assertThat(result.total()).isEqualTo(1);
        verify(deviceMapper, times(1)).insert(any(Device.class));
    }

    @Test
    void shouldNotModifyDevicesWhenHaFails() {
        when(homeAssistantClient.getStates())
                .thenThrow(new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "HA down"));

        DeviceSyncResult result = syncService.sync();

        assertThat(result.error()).contains("HA 不可用");
        verify(deviceMapper, never()).insert(any(Device.class));
        verify(deviceMapper, never()).updateById(any(Device.class));
    }

    @Test
    void shouldSkipWhenAnotherSyncIsRunning() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(homeAssistantClient.getStates()).thenAnswer(invocation -> {
            entered.countDown();
            release.await(2, TimeUnit.SECONDS);
            return List.of(state("light.dorm", "宿舍1", "on", "brightness"));
        });

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<DeviceSyncResult> first = executor.submit(syncService::sync);
            assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();

            DeviceSyncResult second = syncService.sync();
            assertThat(second.skipped()).isTrue();

            release.countDown();
            DeviceSyncResult firstResult = first.get(2, TimeUnit.SECONDS);
            assertThat(firstResult.skipped()).isFalse();
            assertThat(firstResult.added()).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }

    private Device device(String entityId, String friendlyName, String room, String aliases,
                          int enabled, int available) {
        Device device = new Device();
        device.setId(1L);
        device.setUserId(1L);
        device.setEntityId(entityId);
        device.setFriendlyName(friendlyName);
        device.setDomain(entityId.substring(0, entityId.indexOf('.')));
        device.setRoom(room);
        device.setAliases(aliases);
        device.setCapabilities("{}");
        device.setEnabled(enabled);
        device.setAvailable(available);
        device.setVectorStatus(0);
        return device;
    }

    private HomeAssistantState state(String entityId, String friendlyName, String state,
                                     String... colorModes) {
        ObjectNode attributes = objectMapper.createObjectNode();
        attributes.put("friendly_name", friendlyName);
        ArrayNode modes = attributes.putArray("supported_color_modes");
        for (String mode : colorModes) {
            modes.add(mode);
        }
        return new HomeAssistantState(entityId, state, attributes);
    }
}
