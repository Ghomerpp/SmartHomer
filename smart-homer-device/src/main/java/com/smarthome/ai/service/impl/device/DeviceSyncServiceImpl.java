package com.smarthome.ai.service.impl.device;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.smarthome.ai.client.HomeAssistantClient;
import com.smarthome.ai.common.constant.DeviceConstants;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.dto.ha.HomeAssistantState;
import com.smarthome.ai.dto.resp.device.DeviceSyncResult;
import com.smarthome.ai.entity.device.Device;
import com.smarthome.ai.mapper.device.DeviceMapper;
import com.smarthome.ai.service.device.DeviceSyncService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

@Service
public class DeviceSyncServiceImpl implements DeviceSyncService {

    private static final Logger log = LoggerFactory.getLogger(DeviceSyncServiceImpl.class);
    private static final long LOCAL_USER_ID = 1L;

    private final HomeAssistantClient homeAssistantClient;
    private final DeviceMapper deviceMapper;
    private final ObjectMapper objectMapper;

    /**
     * 进程内互斥：定时同步和手动同步同时触发时，只允许一个执行。
     * compareAndSet 失败说明已有同步在跑，直接返回 skipped，不阻塞调用方。
     */
    private final AtomicBoolean syncing = new AtomicBoolean(false);

    public DeviceSyncServiceImpl(HomeAssistantClient homeAssistantClient,
                                 DeviceMapper deviceMapper,
                                 ObjectMapper objectMapper) {
        this.homeAssistantClient = homeAssistantClient;
        this.deviceMapper = deviceMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public DeviceSyncResult sync() {
        if (!syncing.compareAndSet(false, true)) {
            log.info("设备同步正在进行中，跳过本次触发");
            return DeviceSyncResult.alreadyRunning();
        }

        long startNanos = System.nanoTime();
        try {
            List<HomeAssistantState> states;
            try {
                states = homeAssistantClient.getStates();
            } catch (BusinessException e) {
                log.warn("设备同步失败，HA 不可用: {}", e.getMessage());
                return DeviceSyncResult.failed("HA 不可用: " + e.getMessage());
            }
            if (states == null) {
                states = List.of();
            }

            List<HomeAssistantState> controllable = states.stream()
                    .filter(state -> state.entityId() != null)
                    .filter(state -> DeviceConstants.CONTROLLABLE_DOMAINS.contains(domainOf(state.entityId())))
                    .toList();

            List<Device> existingDevices = deviceMapper.selectList(
                    new LambdaQueryWrapper<Device>().eq(Device::getUserId, LOCAL_USER_ID));
            if (existingDevices == null) {
                existingDevices = List.of();
            }
            Map<String, Device> existingByEntity = existingDevices.stream()
                    .collect(Collectors.toMap(Device::getEntityId, device -> device, (first, second) -> first));

            LocalDateTime now = LocalDateTime.now();
            int added = 0;
            int updated = 0;
            Set<String> seenEntityIds = new HashSet<>();

            for (HomeAssistantState state : controllable) {
                String entityId = state.entityId();
                seenEntityIds.add(entityId);
                String domain = domainOf(entityId);
                String capabilities = buildCapabilities(state);
                Device existing = existingByEntity.get(entityId);

                if (existing == null) {
                    Device device = new Device();
                    device.setUserId(LOCAL_USER_ID);
                    device.setEntityId(entityId);
                    device.setFriendlyName(state.friendlyName());
                    device.setDomain(domain);
                    device.setAliases(state.friendlyName());
                    device.setCapabilities(capabilities);
                    device.setEnabled(1);
                    device.setAvailable(1);
                    device.setLastSeenAt(now);
                    device.setVectorStatus(0);
                    deviceMapper.insert(device);
                    added++;
                } else {
                    // 只更新 HA 来源字段；aliases、room、enabled 保留用户维护的值
                    existing.setFriendlyName(state.friendlyName());
                    existing.setDomain(domain);
                    existing.setCapabilities(capabilities);
                    existing.setAvailable(1);
                    existing.setLastSeenAt(now);
                    existing.setUpdatedAt(null);
                    deviceMapper.updateById(existing);
                    updated++;
                }
            }

            int removed = 0;
            for (Device device : existingDevices) {
                if (seenEntityIds.contains(device.getEntityId())) {
                    continue;
                }
                // HA 中已不存在的设备，数据库同步删除
                deviceMapper.deleteById(device.getId());
                removed++;
            }

            long durationMs = (System.nanoTime() - startNanos) / 1_000_000;
            log.info("设备同步完成: added={}, updated={}, removed={}, total={}, durationMs={}",
                    added, updated, removed, controllable.size(), durationMs);
            return new DeviceSyncResult(added, updated, removed,
                    controllable.size(), durationMs, false, null);
        } catch (Exception e) {
            log.error("设备同步异常", e);
            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            return DeviceSyncResult.failed(message);
        } finally {
            syncing.set(false);
        }
    }

    private String domainOf(String entityId) {
        int dot = entityId.indexOf('.');
        return dot > 0 ? entityId.substring(0, dot) : "";
    }

    private String buildCapabilities(HomeAssistantState state) {
        ObjectNode capabilities = objectMapper.createObjectNode();
        JsonNode attributes = state.attributes();
        if (attributes != null && attributes.isObject()) {
            copyIfPresent(attributes, capabilities, "supported_color_modes");
            copyIfPresent(attributes, capabilities, "min_color_temp_kelvin");
            copyIfPresent(attributes, capabilities, "max_color_temp_kelvin");
            copyIfPresent(attributes, capabilities, "device_class");
            copyIfPresent(attributes, capabilities, "supported_features");
        }
        return capabilities.toString();
    }

    private void copyIfPresent(JsonNode source, ObjectNode target, String field) {
        JsonNode value = source.get(field);
        if (value != null && !value.isNull()) {
            target.set(field, value);
        }
    }
}
