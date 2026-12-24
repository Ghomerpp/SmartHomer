package com.smarthome.ai.service.impl.device;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.smarthome.ai.client.HomeAssistantClient;
import com.smarthome.ai.common.constant.DeviceConstants;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.common.security.DeviceScopeContext;
import com.smarthome.ai.dto.ha.HomeAssistantState;
import com.smarthome.ai.dto.resp.device.DeviceView;
import com.smarthome.ai.entity.device.Device;
import com.smarthome.ai.mapper.device.DeviceMapper;
import com.smarthome.ai.service.device.DeviceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class DeviceServiceImpl implements DeviceService {

    private static final Logger log = LoggerFactory.getLogger(DeviceServiceImpl.class);
    private static final long LOCAL_USER_ID = 1L;

    private final HomeAssistantClient homeAssistantClient;
    private final DeviceMapper deviceMapper;
    private final ObjectMapper objectMapper;

    public DeviceServiceImpl(HomeAssistantClient homeAssistantClient,
                             DeviceMapper deviceMapper,
                             ObjectMapper objectMapper) {
        this.homeAssistantClient = homeAssistantClient;
        this.deviceMapper = deviceMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public HomeAssistantState resolveDevice(String deviceName, String domain) {
        Long roomId = DeviceScopeContext.currentRoomId();
        if (roomId != null) {
            return resolveScopedDevice(roomId, deviceName, domain);
        }

        if (!StringUtils.hasText(deviceName)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "设备名称不能为空");
        }

        HomeAssistantState mapped = resolveFromDeviceTable(deviceName, domain);
        if (mapped != null) {
            return mapped;
        }

        List<HomeAssistantState> candidates = homeAssistantClient.getStates().stream()
                .filter(state -> state.entityId() != null && state.entityId().startsWith(domain + "."))
                .toList();

        List<HomeAssistantState> exactMatches = candidates.stream()
                .filter(state -> state.entityId().equalsIgnoreCase(deviceName)
                        || state.friendlyName().equalsIgnoreCase(deviceName))
                .toList();
        if (exactMatches.size() == 1) {
            return exactMatches.get(0);
        }
        if (exactMatches.size() > 1) {
            throw ambiguousState(deviceName, exactMatches);
        }

        String query = deviceName.trim().toLowerCase(Locale.ROOT);
        List<HomeAssistantState> fuzzyMatches = candidates.stream()
                .filter(state -> matches(state.friendlyName(), query))
                .toList();
        if (fuzzyMatches.size() == 1) {
            return fuzzyMatches.get(0);
        }
        if (fuzzyMatches.isEmpty()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "没有找到叫「" + deviceName + "」的设备");
        }
        throw ambiguousState(deviceName, fuzzyMatches);
    }

    @Override
    public String buildDeviceContext() {
        Long roomId = DeviceScopeContext.currentRoomId();
        List<Device> devices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .eq(Device::getUserId, LOCAL_USER_ID)
                .eq(Device::getEnabled, 1)
                .eq(roomId != null, Device::getRoomId, roomId));
        if (devices == null) {
            devices = List.of();
        }

        List<HomeAssistantState> haStates = List.of();
        try {
            haStates = homeAssistantClient.getStates();
            if (haStates == null) {
                haStates = List.of();
            }
        } catch (BusinessException e) {
            log.warn("获取设备状态失败，设备上下文将不包含实时状态: {}", e.getMessage());
        }

        Map<String, String> stateById = new HashMap<>();
        for (HomeAssistantState state : haStates) {
            if (state.entityId() != null) {
                stateById.put(state.entityId(), state.state());
            }
        }

        Set<String> tableEntityIds = devices.stream()
                .map(Device::getEntityId)
                .collect(Collectors.toSet());
        List<HomeAssistantState> unsynced = roomId != null ? List.of() : haStates.stream()
                .filter(state -> state.entityId() != null)
                .filter(state -> DeviceConstants.CONTROLLABLE_DOMAINS.contains(domainOf(state.entityId())))
                .filter(state -> !tableEntityIds.contains(state.entityId()))
                .toList();

        if (devices.isEmpty() && unsynced.isEmpty()) {
            return roomId != null
                    ? "当前房间暂无可控设备，不要调用任何设备控制工具。"
                    : "当前没有已配置的可控设备。";
        }

        StringBuilder context = new StringBuilder(roomId != null
                ? "当前房间可控设备（只能控制这些，禁止控制其他房间的设备）：\n"
                : "当前可控设备（必须以此为准，不要编造不存在的设备）：\n");
        for (Device device : devices) {
            String state = stateById.get(device.getEntityId());
            if (!StringUtils.hasText(state)) {
                state = "unknown";
            }
            context.append("- ").append(device.getFriendlyName());
            if (StringUtils.hasText(device.getRoom())) {
                context.append("（房间：").append(device.getRoom()).append("）");
            }
            if (StringUtils.hasText(device.getAliases())) {
                context.append("，别名：").append(device.getAliases());
            }
            context.append("，状态：").append(state).append("\n");
        }
        for (HomeAssistantState state : unsynced) {
            context.append("- ").append(state.friendlyName())
                    .append("（HA 实时发现，尚未同步）")
                    .append("，状态：").append(StringUtils.hasText(state.state()) ? state.state() : "unknown")
                    .append("\n");
        }
        context.append("状态为 unavailable 的设备当前不在线，不要声称已经控制它；"
                + "只有调用工具并拿到结果后才能说操作成功。");
        return context.toString();
    }

    @Override
    public List<DeviceView> listDevices() {
        List<Device> devices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .eq(Device::getUserId, LOCAL_USER_ID)
                .orderByAsc(Device::getId));
        if (devices == null) {
            devices = List.of();
        }

        List<HomeAssistantState> haStates = List.of();
        try {
            haStates = homeAssistantClient.getStates();
            if (haStates == null) {
                haStates = List.of();
            }
        } catch (BusinessException e) {
            log.warn("获取设备状态失败，设备列表将显示为 unknown: {}", e.getMessage());
        }

        Map<String, HomeAssistantState> stateByEntity = new HashMap<>();
        for (HomeAssistantState state : haStates) {
            if (state.entityId() != null) {
                stateByEntity.put(state.entityId(), state);
            }
        }

        List<DeviceView> views = new ArrayList<>();
        Set<String> seenEntityIds = new HashSet<>();
        for (Device device : devices) {
            HomeAssistantState state = stateByEntity.get(device.getEntityId());
            String stateValue = state == null ? "unknown" : normalizeState(state.state());
            views.add(new DeviceView(
                    device.getId(),
                    device.getEntityId(),
                    device.getFriendlyName(),
                    device.getDomain(),
                    device.getRoom(),
                    device.getAliases(),
                    device.getEnabled(),
                    device.getAvailable(),
                    true,
                    isOnline(stateValue),
                    stateValue));
            seenEntityIds.add(device.getEntityId());
        }

        for (HomeAssistantState state : haStates) {
            if (state.entityId() == null || seenEntityIds.contains(state.entityId())) {
                continue;
            }
            String domain = domainOf(state.entityId());
            if (!DeviceConstants.CONTROLLABLE_DOMAINS.contains(domain)) {
                continue;
            }
            String stateValue = normalizeState(state.state());
            views.add(new DeviceView(
                    null,
                    state.entityId(),
                    state.friendlyName(),
                    domain,
                    null,
                    null,
                    1,
                    1,
                    false,
                    isOnline(stateValue),
                    stateValue));
        }
        return views;
    }

    private String normalizeState(String state) {
        return StringUtils.hasText(state) ? state : "unknown";
    }

    private boolean isOnline(String state) {
        return !"unavailable".equalsIgnoreCase(state) && !"unknown".equalsIgnoreCase(state);
    }

    private String domainOf(String entityId) {
        int dot = entityId.indexOf('.');
        return dot > 0 ? entityId.substring(0, dot) : "";
    }

    private HomeAssistantState resolveScopedDevice(Long roomId, String deviceName, String domain) {
        List<Device> devices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .eq(Device::getUserId, LOCAL_USER_ID)
                .eq(Device::getDomain, domain)
                .eq(Device::getEnabled, 1)
                .eq(Device::getRoomId, roomId));
        String label = domainLabel(domain);
        if (devices == null || devices.isEmpty()) {
            throw new BusinessException(ResultCode.PARAM_ERROR,
                    "当前房间没有可控制的" + label + "设备");
        }
        if (!StringUtils.hasText(deviceName)) {
            if (devices.size() == 1) {
                return toState(devices.get(0));
            }
            throw new BusinessException(ResultCode.PARAM_ERROR,
                    "当前房间有多台" + label + "设备，请说明要控制哪一台");
        }

        List<Device> exactMatches = devices.stream()
                .filter(device -> names(device).stream()
                        .anyMatch(name -> name.equalsIgnoreCase(deviceName)))
                .toList();
        if (exactMatches.size() == 1) {
            return toState(exactMatches.get(0));
        }
        if (exactMatches.size() > 1) {
            throw ambiguousDevice(deviceName, exactMatches);
        }

        String query = deviceName.trim().toLowerCase(Locale.ROOT);
        List<Device> fuzzyMatches = devices.stream()
                .filter(device -> names(device).stream()
                        .anyMatch(name -> matches(name, query)))
                .toList();
        if (fuzzyMatches.size() == 1) {
            return toState(fuzzyMatches.get(0));
        }
        if (fuzzyMatches.size() > 1) {
            throw ambiguousDevice(deviceName, fuzzyMatches);
        }
        if (devices.size() == 1) {
            // 房间内只有一台该类型设备时，允许“关灯”“开空调”这类不带名称的说法
            return toState(devices.get(0));
        }
        throw new BusinessException(ResultCode.PARAM_ERROR,
                "当前房间没有找到叫「" + deviceName + "」的" + label + "设备");
    }

    private String domainLabel(String domain) {
        return switch (domain) {
            case "light" -> "灯光";
            case "switch" -> "开关";
            case "cover" -> "窗帘";
            case "climate" -> "空调";
            default -> "设备";
        };
    }

    private HomeAssistantState resolveFromDeviceTable(String deviceName, String domain) {
        List<Device> devices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .eq(Device::getUserId, LOCAL_USER_ID)
                .eq(Device::getDomain, domain)
                .eq(Device::getEnabled, 1));
        if (devices == null || devices.isEmpty()) {
            return null;
        }

        List<Device> exactMatches = devices.stream()
                .filter(device -> names(device).stream()
                        .anyMatch(name -> name.equalsIgnoreCase(deviceName)))
                .toList();
        if (exactMatches.size() == 1) {
            return toState(exactMatches.get(0));
        }
        if (exactMatches.size() > 1) {
            throw ambiguousDevice(deviceName, exactMatches);
        }

        String query = deviceName.trim().toLowerCase(Locale.ROOT);
        List<Device> fuzzyMatches = devices.stream()
                .filter(device -> names(device).stream()
                        .anyMatch(name -> matches(name, query)))
                .toList();
        if (fuzzyMatches.size() == 1) {
            return toState(fuzzyMatches.get(0));
        }
        if (fuzzyMatches.isEmpty()) {
            return null;
        }
        throw ambiguousDevice(deviceName, fuzzyMatches);
    }

    private List<String> names(Device device) {
        List<String> names = new ArrayList<>();
        if (StringUtils.hasText(device.getFriendlyName())) {
            names.add(device.getFriendlyName());
        }
        if (StringUtils.hasText(device.getAliases())) {
            for (String alias : device.getAliases().split(",")) {
                if (StringUtils.hasText(alias)) {
                    names.add(alias.trim());
                }
            }
        }
        return names;
    }

    private HomeAssistantState toState(Device device) {
        ObjectNode attributes = objectMapper.createObjectNode();
        if (StringUtils.hasText(device.getCapabilities())) {
            try {
                JsonNode parsed = objectMapper.readTree(device.getCapabilities());
                if (parsed != null && parsed.isObject()) {
                    attributes.setAll((ObjectNode) parsed);
                }
            } catch (JsonProcessingException e) {
                log.warn("设备能力 JSON 解析失败: entityId={}", device.getEntityId());
            }
        }
        attributes.put("friendly_name", device.getFriendlyName());
        return new HomeAssistantState(device.getEntityId(), null, attributes);
    }

    private boolean matches(String name, String query) {
        String normalized = name.toLowerCase(Locale.ROOT);
        return normalized.contains(query) || query.contains(normalized);
    }

    private BusinessException ambiguousState(String deviceName, List<HomeAssistantState> matches) {
        String names = matches.stream()
                .map(HomeAssistantState::friendlyName)
                .distinct()
                .collect(Collectors.joining("、"));
        return new BusinessException(ResultCode.PARAM_ERROR,
                "找到多台匹配「" + deviceName + "」的设备：" + names + "，请说得更具体一些");
    }

    private BusinessException ambiguousDevice(String deviceName, List<Device> matches) {
        String names = matches.stream()
                .map(Device::getFriendlyName)
                .distinct()
                .collect(Collectors.joining("、"));
        return new BusinessException(ResultCode.PARAM_ERROR,
                "找到多台匹配「" + deviceName + "」的设备：" + names + "，请说得更具体一些");
    }
}
