package com.smarthome.ai.service.impl.device;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.smarthome.ai.client.HomeAssistantClient;
import com.smarthome.ai.common.constant.DeviceConstants;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.common.security.StaffContext;
import com.smarthome.ai.config.HomeAssistantProperties;
import com.smarthome.ai.dto.ha.HomeAssistantState;
import com.smarthome.ai.dto.resp.device.AdminDeviceView;
import com.smarthome.ai.dto.resp.device.DeviceSyncCheckView;
import com.smarthome.ai.dto.resp.device.DeviceView;
import com.smarthome.ai.entity.device.Device;
import com.smarthome.ai.entity.hotel.Room;
import com.smarthome.ai.mapper.device.DeviceMapper;
import com.smarthome.ai.mapper.hotel.RoomMapper;
import com.smarthome.ai.service.device.DeviceAdminService;
import com.smarthome.ai.service.device.DeviceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class DeviceAdminServiceImpl implements DeviceAdminService {

    private static final Logger log = LoggerFactory.getLogger(DeviceAdminServiceImpl.class);

    private static final long LOCAL_USER_ID = 1L;

    private final DeviceMapper deviceMapper;
    private final RoomMapper roomMapper;
    private final DeviceService deviceService;
    private final HomeAssistantClient homeAssistantClient;
    private final HomeAssistantProperties homeAssistantProperties;

    public DeviceAdminServiceImpl(DeviceMapper deviceMapper,
                                  RoomMapper roomMapper,
                                  DeviceService deviceService,
                                  HomeAssistantClient homeAssistantClient,
                                  HomeAssistantProperties homeAssistantProperties) {
        this.deviceMapper = deviceMapper;
        this.roomMapper = roomMapper;
        this.deviceService = deviceService;
        this.homeAssistantClient = homeAssistantClient;
        this.homeAssistantProperties = homeAssistantProperties;
    }

    @Override
    public List<AdminDeviceView> list() {
        StaffContext.requireSuperAdmin();

        List<Device> devices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .eq(Device::getUserId, LOCAL_USER_ID)
                .orderByAsc(Device::getId));
        List<DeviceView> haViews = deviceService.listDevices();
        Map<String, DeviceView> stateMap = haViews.stream()
                .filter(view -> view.entityId() != null)
                .collect(Collectors.toMap(DeviceView::entityId, Function.identity(), (a, b) -> a));

        List<Long> roomIds = devices == null ? List.of() : devices.stream()
                .map(Device::getRoomId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, Room> rooms = roomIds.isEmpty() ? Map.of()
                : roomMapper.selectBatchIds(roomIds).stream()
                .collect(Collectors.toMap(Room::getId, Function.identity()));

        List<AdminDeviceView> result = new ArrayList<>();
        Set<String> seenEntities = new HashSet<>();
        if (devices != null) {
            for (Device device : devices) {
                // HA 中已删除的设备由同步任务标记 available=0，保留记录但不再展示
                if (Integer.valueOf(0).equals(device.getAvailable())) {
                    continue;
                }
                Room room = device.getRoomId() == null ? null : rooms.get(device.getRoomId());
                result.add(toView(device, room,
                        stateMap.get(device.getEntityId()), true));
                seenEntities.add(device.getEntityId());
            }
        }

        // HA 新发现、尚未入库的设备：直接展示，页面会自动触发同步入库
        for (DeviceView view : haViews) {
            if (view.id() != null || !StringUtils.hasText(view.entityId())
                    || seenEntities.contains(view.entityId())) {
                continue;
            }
            result.add(new AdminDeviceView(null, null, null, null,
                    view.entityId(), view.friendlyName(), view.domain(),
                    null, null, view.enabled(), view.available(),
                    view.online(), view.state(), false, null));
            seenEntities.add(view.entityId());
        }
        return result;
    }

    @Override
    public DeviceSyncCheckView syncCheck() {
        StaffContext.requireSuperAdmin();

        List<Device> dbDevices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .select(Device::getEntityId)
                .eq(Device::getUserId, LOCAL_USER_ID)
                .eq(Device::getAvailable, 1));
        Set<String> dbEntities = dbDevices.stream()
                .map(Device::getEntityId)
                .filter(StringUtils::hasText)
                .collect(Collectors.toSet());

        try {
            List<HomeAssistantState> states = homeAssistantClient.getStates();
            Set<String> haEntities = states.stream()
                    .filter(state -> state.entityId() != null)
                    .filter(state -> DeviceConstants.CONTROLLABLE_DOMAINS
                            .contains(domainOf(state.entityId())))
                    .map(HomeAssistantState::entityId)
                    .collect(Collectors.toSet());
            return new DeviceSyncCheckView(dbEntities.size(), haEntities.size(),
                    !dbEntities.equals(haEntities), null);
        } catch (BusinessException e) {
            return new DeviceSyncCheckView(dbEntities.size(), 0, false, e.getMessage());
        } catch (Exception e) {
            return new DeviceSyncCheckView(dbEntities.size(), 0, false, "读取 HA 设备失败");
        }
    }

    @Override
    public AdminDeviceView bindRoom(Long deviceId, Long roomId) {
        StaffContext.requireSuperAdmin();
        if (deviceId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "设备 ID 不能为空");
        }
        Device device = deviceMapper.selectById(deviceId);
        if (device == null || device.getUserId() == null
                || device.getUserId().longValue() != LOCAL_USER_ID) {
            throw new BusinessException(ResultCode.NOT_FOUND, "设备不存在");
        }

        Room room = null;
        if (roomId != null) {
            room = roomMapper.selectById(roomId);
            if (room == null) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "房间不存在");
            }
        }

        deviceMapper.update(null, new LambdaUpdateWrapper<Device>()
                .eq(Device::getId, deviceId)
                .set(Device::getRoomId, roomId)
                .set(Device::getRoom, room == null ? null : room.getRoomNo()));
        log.info("绑定设备房间: deviceId={}, entityId={}, roomId={}",
                deviceId, device.getEntityId(), roomId);
        return toView(deviceMapper.selectById(deviceId), room, null, true);
    }

    @Override
    public String consoleUrl() {
        StaffContext.requireSuperAdmin();
        String url = homeAssistantProperties.getBaseUrl();
        if (!StringUtils.hasText(url)) {
            throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "未配置 Home Assistant 地址");
        }
        return url.trim();
    }

    private String domainOf(String entityId) {
        int dot = entityId.indexOf('.');
        return dot > 0 ? entityId.substring(0, dot) : "";
    }

    private AdminDeviceView toView(Device device, Room room, DeviceView stateView, boolean synced) {
        boolean online = stateView != null && stateView.online();
        String state = stateView == null ? null : stateView.state();
        return new AdminDeviceView(device.getId(),
                device.getRoomId(),
                room == null ? null : room.getRoomNo(),
                room == null ? null : room.getFloor(),
                device.getEntityId(),
                device.getFriendlyName(),
                device.getDomain(),
                device.getRoom(),
                device.getAliases(),
                device.getEnabled(),
                device.getAvailable(),
                online,
                state,
                synced,
                device.getCreatedAt());
    }
}
