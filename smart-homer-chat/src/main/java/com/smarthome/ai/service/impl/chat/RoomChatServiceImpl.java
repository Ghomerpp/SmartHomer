package com.smarthome.ai.service.impl.chat;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.common.security.DeviceScopeContext;
import com.smarthome.ai.common.security.RoomDeviceContext;
import com.smarthome.ai.common.security.RoomDevicePrincipal;
import com.smarthome.ai.dto.resp.chat.ChatMessageView;
import com.smarthome.ai.entity.device.Device;
import com.smarthome.ai.entity.hotel.Guest;
import com.smarthome.ai.entity.preference.GuestPreference;
import com.smarthome.ai.entity.hotel.GuestStay;
import com.smarthome.ai.mapper.device.DeviceMapper;
import com.smarthome.ai.mapper.hotel.GuestMapper;
import com.smarthome.ai.mapper.preference.GuestPreferenceMapper;
import com.smarthome.ai.mapper.hotel.GuestStayMapper;
import com.smarthome.ai.service.chat.ChatService;
import com.smarthome.ai.service.chat.RoomChatService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

@Service
public class RoomChatServiceImpl implements RoomChatService {

    private static final Logger log = LoggerFactory.getLogger(RoomChatServiceImpl.class);

    private static final String STAY_IN_HOUSE = "IN_HOUSE";
    private static final String PREFERENCE_ACTIVE = "ACTIVE";
    private static final int PREFERENCE_LIMIT = 10;
    private static final long LOCAL_USER_ID = 1L;

    private final GuestStayMapper guestStayMapper;
    private final GuestMapper guestMapper;
    private final GuestPreferenceMapper preferenceMapper;
    private final DeviceMapper deviceMapper;
    private final ChatService chatService;

    public RoomChatServiceImpl(GuestStayMapper guestStayMapper,
                               GuestMapper guestMapper,
                               GuestPreferenceMapper preferenceMapper,
                               DeviceMapper deviceMapper,
                               ChatService chatService) {
        this.guestStayMapper = guestStayMapper;
        this.guestMapper = guestMapper;
        this.preferenceMapper = preferenceMapper;
        this.deviceMapper = deviceMapper;
        this.chatService = chatService;
    }

    @Override
    public String sessionId(RoomDevicePrincipal device) {
        StayContext context = resolveStay(device);
        return chatService.ensureStaySession(context.stay().getId());
    }

    @Override
    public void stream(RoomDevicePrincipal device, String message, Consumer<String> onDelta) {
        StayContext context = resolveStay(device);
        String sessionId = chatService.ensureStaySession(context.stay().getId());
        String preferenceContext = buildPreferenceContext(context, device);
        log.info("房间对话: roomNo={}, stayId={}, guestId={}",
                device.roomNo(), context.stay().getId(), context.stay().getGuestId());
        DeviceScopeContext.set(device.roomId(), device.hotelId());
        try {
            chatService.chatStreamForStay(sessionId, context.stay().getId(),
                    message, preferenceContext, onDelta);
        } finally {
            DeviceScopeContext.clear();
        }
    }

    @Override
    public List<ChatMessageView> messages() {
        StayContext context = resolveStay(RoomDeviceContext.require());
        String sessionId = chatService.ensureStaySession(context.stay().getId());
        return chatService.loadStayMessages(sessionId, context.stay().getId());
    }

    private StayContext resolveStay(RoomDevicePrincipal device) {
        if (device == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "房间设备未配对");
        }
        GuestStay stay = guestStayMapper.selectOne(new LambdaQueryWrapper<GuestStay>()
                .eq(GuestStay::getRoomId, device.roomId())
                .eq(GuestStay::getStatus, STAY_IN_HOUSE)
                .orderByDesc(GuestStay::getId)
                .last("LIMIT 1"));
        if (stay == null) {
            throw new BusinessException(ResultCode.FORBIDDEN, "房间未入住，AI 服务未开启");
        }
        Guest guest = guestMapper.selectById(stay.getGuestId());
        return new StayContext(stay, guest);
    }

    private String buildPreferenceContext(StayContext context, RoomDevicePrincipal device) {
        String guestName = context.guest() == null ? "住客" : context.guest().getDisplayName();
        StringBuilder builder = new StringBuilder();
        builder.append("你现在的身份是酒店 ").append(device.roomNo())
                .append(" 房的客房智能助手，不是全屋助手，不要自称全屋智能助手。\n");
        builder.append("当前房间住客：").append(guestName)
                .append("。你正在为该房间提供客房服务。\n");
        appendRoomDeviceHint(builder, device.roomId());

        List<GuestPreference> preferences = preferenceMapper.selectList(
                new LambdaQueryWrapper<GuestPreference>()
                        .eq(GuestPreference::getGuestId, context.stay().getGuestId())
                        .eq(GuestPreference::getStatus, PREFERENCE_ACTIVE)
                        .orderByDesc(GuestPreference::getId)
                        .last("LIMIT " + PREFERENCE_LIMIT));
        if (preferences.isEmpty()) {
            builder.append("暂无已知长期偏好，不要编造住客喜好。\n");
            return builder.toString();
        }

        builder.append("已知长期偏好（只在相关时自然使用，不要主动逐条复述）：\n");
        for (GuestPreference preference : preferences) {
            if (!StringUtils.hasText(preference.getContent())) {
                continue;
            }
            builder.append("- ");
            if (StringUtils.hasText(preference.getCategory())) {
                builder.append("[").append(preference.getCategory()).append("] ");
            }
            builder.append(preference.getContent().trim()).append("\n");
        }
        return builder.toString();
    }

    private void appendRoomDeviceHint(StringBuilder builder, Long roomId) {
        List<Device> devices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .eq(Device::getUserId, LOCAL_USER_ID)
                .eq(Device::getEnabled, 1)
                .eq(Device::getRoomId, roomId));
        if (devices.isEmpty()) {
            builder.append("本房间暂无可控设备，不要执行设备控制。\n");
            return;
        }
        builder.append("本房间已绑定设备（只能控制这些）：\n");
        Map<String, Long> countsByDomain = new java.util.HashMap<>();
        for (Device device : devices) {
            countsByDomain.merge(device.getDomain(), 1L, Long::sum);
            builder.append("- ").append(device.getFriendlyName())
                    .append("（类型：").append(device.getDomain());
            if (StringUtils.hasText(device.getAliases())) {
                builder.append("，别名：").append(device.getAliases());
            }
            builder.append("）\n");
        }
        if (countsByDomain.getOrDefault("light", 0L) == 1L) {
            builder.append("规则：本房间只有一台灯光设备，用户说“关灯/开灯/打开房间的灯/调亮/调暗”时，"
                    + "直接把该设备作为目标调用 control_light，不要反问是哪盏灯。\n");
        }
        if (countsByDomain.getOrDefault("climate", 0L) == 1L) {
            builder.append("规则：本房间只有一台空调，用户说“关空调/开空调/调温度”时直接控制它。\n");
        }
        builder.append("重要：历史消息里的“离线/失败”结论可能已经过时，每次用户要求控制设备时"
                + "都必须重新调用工具校验并执行，不能直接沿用历史结论。\n");
        builder.append("只要设备当前状态不是 unavailable/unknown，就必须调用工具；"
                + "只有工具明确返回“不在线”时，才能告诉用户设备离线。\n");
    }

    private record StayContext(GuestStay stay, Guest guest) {
    }
}
