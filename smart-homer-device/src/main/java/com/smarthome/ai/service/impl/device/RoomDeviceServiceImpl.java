package com.smarthome.ai.service.impl.device;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.common.security.RoomDeviceContext;
import com.smarthome.ai.common.security.RoomDevicePrincipal;
import com.smarthome.ai.common.security.StaffContext;
import com.smarthome.ai.common.security.StaffPrincipal;
import com.smarthome.ai.dto.req.device.CreateRoomDevicesRequest;
import com.smarthome.ai.dto.req.device.PairRoomDeviceRequest;
import com.smarthome.ai.dto.req.device.UpdateRoomDeviceRequest;
import com.smarthome.ai.dto.resp.device.RoomDeviceBatchView;
import com.smarthome.ai.dto.resp.device.RoomDeviceView;
import com.smarthome.ai.dto.resp.device.RoomPairCodeView;
import com.smarthome.ai.dto.resp.device.RoomPairResult;
import com.smarthome.ai.dto.resp.device.RoomStatusView;
import com.smarthome.ai.entity.audit.AuditLog;
import com.smarthome.ai.entity.hotel.Guest;
import com.smarthome.ai.entity.hotel.GuestStay;
import com.smarthome.ai.entity.hotel.Hotel;
import com.smarthome.ai.entity.hotel.Room;
import com.smarthome.ai.entity.device.RoomDevice;
import com.smarthome.ai.mapper.audit.AuditLogMapper;
import com.smarthome.ai.mapper.hotel.GuestMapper;
import com.smarthome.ai.mapper.hotel.GuestStayMapper;
import com.smarthome.ai.mapper.hotel.HotelMapper;
import com.smarthome.ai.mapper.device.RoomDeviceMapper;
import com.smarthome.ai.mapper.hotel.RoomMapper;
import com.smarthome.ai.service.device.RoomDeviceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class RoomDeviceServiceImpl implements RoomDeviceService {

    private static final Logger log = LoggerFactory.getLogger(RoomDeviceServiceImpl.class);

    private static final int STATUS_UNPAIRED = 0;
    private static final int STATUS_NORMAL = 1;
    private static final int STATUS_DISABLED = 2;

    private static final String TYPE_TABLET = "TABLET";
    private static final Set<String> DEVICE_TYPES = Set.of("TABLET", "VOICE", "TERMINAL");

    private static final String STAY_IN_HOUSE = "IN_HOUSE";
    private static final String TOKEN_PREFIX = "rd_";
    private static final String SEEN_KEY_PREFIX = "room:device:seen:";
    private static final String PAIR_FAIL_KEY_PREFIX = "room:pair:fail:";
    private static final int PAIR_FAIL_LIMIT = 5;
    private static final int PAIR_CODE_TTL_HOURS = 24;
    private static final Duration ONLINE_WINDOW = Duration.ofMinutes(2);

    private static final SecureRandom RANDOM = new SecureRandom();

    private final RoomDeviceMapper roomDeviceMapper;
    private final RoomMapper roomMapper;
    private final HotelMapper hotelMapper;
    private final GuestStayMapper guestStayMapper;
    private final GuestMapper guestMapper;
    private final AuditLogMapper auditLogMapper;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public RoomDeviceServiceImpl(RoomDeviceMapper roomDeviceMapper,
                                 RoomMapper roomMapper,
                                 HotelMapper hotelMapper,
                                 GuestStayMapper guestStayMapper,
                                 GuestMapper guestMapper,
                                 AuditLogMapper auditLogMapper,
                                 StringRedisTemplate redisTemplate,
                                 ObjectMapper objectMapper) {
        this.roomDeviceMapper = roomDeviceMapper;
        this.roomMapper = roomMapper;
        this.hotelMapper = hotelMapper;
        this.guestStayMapper = guestStayMapper;
        this.guestMapper = guestMapper;
        this.auditLogMapper = auditLogMapper;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RoomDeviceBatchView batchCreate(CreateRoomDevicesRequest request) {
        StaffPrincipal staff = StaffContext.requireSuperAdmin();
        int from = request.floorFrom();
        int to = request.floorTo();
        if (from > to) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "起始楼层不能大于结束楼层");
        }
        Long hotelId = request.hotelId() != null ? request.hotelId() : staff.hotelId();
        if (hotelId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "请指定酒店");
        }
        Hotel hotel = hotelMapper.selectById(hotelId);
        if (hotel == null || hotel.getStatus() == null || hotel.getStatus() != 1) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "酒店不存在或已停用");
        }

        String deviceType = normalizeType(request.deviceType());
        String suffix = request.suffix().trim().toUpperCase(Locale.ROOT);
        if (!suffix.matches("[A-Z0-9_-]{1,16}")) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "设备编号后缀只能包含字母、数字、下划线或短横线");
        }

        List<Room> rooms = roomMapper.selectList(new LambdaQueryWrapper<Room>()
                .eq(Room::getHotelId, hotelId));
        List<Room> targets = rooms.stream()
                .filter(room -> inFloorRange(room.getFloor(), from, to))
                .toList();
        if (targets.isEmpty()) {
            return new RoomDeviceBatchView(0, 0);
        }

        Set<String> existing = roomDeviceMapper.selectList(new LambdaQueryWrapper<RoomDevice>()
                        .eq(RoomDevice::getHotelId, hotelId))
                .stream()
                .map(RoomDevice::getDeviceNo)
                .collect(Collectors.toSet());

        int created = 0;
        int skipped = 0;
        for (Room room : targets) {
            String deviceNo = room.getRoomNo() + "-" + suffix;
            if (existing.contains(deviceNo)) {
                skipped++;
                continue;
            }
            RoomDevice device = new RoomDevice();
            device.setHotelId(hotelId);
            device.setRoomId(room.getId());
            device.setDeviceNo(deviceNo);
            device.setDeviceType(deviceType);
            device.setName(room.getRoomNo() + " 房设备");
            device.setStatus(STATUS_UNPAIRED);
            roomDeviceMapper.insert(device);
            existing.add(deviceNo);
            created++;
        }
        log.info("批量创建房间设备: hotelId={}, floors={}-{}, created={}, skipped={}",
                hotelId, from, to, created, skipped);
        auditStaff(staff, "ROOM_DEVICE_BATCH_CREATE", null,
                "{\"floorFrom\":" + from + ",\"floorTo\":" + to + ",\"created\":" + created
                        + ",\"skipped\":" + skipped + "}", hotelId);
        return new RoomDeviceBatchView(created, skipped);
    }

    @Override
    public List<RoomDeviceView> list(Long hotelId, String floor, Integer status, String keyword) {
        StaffPrincipal staff = StaffContext.requireStaff();
        Long effectiveHotelId = staff.isSuperAdmin() ? hotelId : staff.hotelId();
        if (!staff.isSuperAdmin() && effectiveHotelId == null) {
            return List.of();
        }

        LambdaQueryWrapper<RoomDevice> wrapper = new LambdaQueryWrapper<RoomDevice>()
                .eq(effectiveHotelId != null, RoomDevice::getHotelId, effectiveHotelId)
                .eq(status != null, RoomDevice::getStatus, status)
                .orderByAsc(RoomDevice::getId);
        List<RoomDevice> devices = roomDeviceMapper.selectList(wrapper);
        if (devices.isEmpty()) {
            return List.of();
        }

        List<Long> roomIds = devices.stream().map(RoomDevice::getRoomId).distinct().toList();
        Map<Long, Room> rooms = roomMapper.selectBatchIds(roomIds).stream()
                .collect(Collectors.toMap(Room::getId, Function.identity()));

        String floorFilter = StringUtils.hasText(floor) ? floor.trim() : null;
        String kw = StringUtils.hasText(keyword) ? keyword.trim().toLowerCase(Locale.ROOT) : null;

        List<RoomDeviceView> views = new ArrayList<>();
        for (RoomDevice device : devices) {
            Room room = rooms.get(device.getRoomId());
            if (room == null) {
                continue;
            }
            if (floorFilter != null && !floorFilter.equals(room.getFloor())) {
                continue;
            }
            if (kw != null) {
                String haystack = (room.getRoomNo() + " " + device.getDeviceNo()
                        + " " + (device.getName() == null ? "" : device.getName())).toLowerCase(Locale.ROOT);
                if (!haystack.contains(kw)) {
                    continue;
                }
            }
            views.add(toView(device, room));
        }
        views.sort(Comparator.comparingInt((RoomDeviceView v) -> numericRoomNo(v.roomNo()))
                .thenComparing(RoomDeviceView::deviceNo));
        return views;
    }

    @Override
    public RoomPairCodeView generatePairCode(Long deviceId) {
        StaffPrincipal staff = StaffContext.requireSuperAdmin();
        RoomDevice device = requireDevice(deviceId);
        StaffContext.requireHotelAccess(device.getHotelId());
        if (Integer.valueOf(STATUS_DISABLED).equals(device.getStatus())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "设备已停用，请先启用");
        }

        String code = null;
        String hash = null;
        for (int i = 0; i < 5; i++) {
            String candidate = String.format("%06d", RANDOM.nextInt(1_000_000));
            String candidateHash = sha256(candidate);
            Long exists = roomDeviceMapper.selectCount(new LambdaQueryWrapper<RoomDevice>()
                    .eq(RoomDevice::getPairCodeHash, candidateHash));
            if (exists == null || exists == 0) {
                code = candidate;
                hash = candidateHash;
                break;
            }
        }
        if (code == null) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "生成配对码失败，请重试");
        }

        LocalDateTime expiresAt = LocalDateTime.now().plusHours(PAIR_CODE_TTL_HOURS);
        roomDeviceMapper.update(null, new LambdaUpdateWrapper<RoomDevice>()
                .eq(RoomDevice::getId, deviceId)
                .set(RoomDevice::getPairCodeHash, hash)
                .set(RoomDevice::getPairCodeExpiresAt, expiresAt));

        Room room = roomMapper.selectById(device.getRoomId());
        auditStaff(staff, "ROOM_DEVICE_PAIR_CODE", device.getId(),
                "{\"roomNo\":\"" + (room == null ? "" : room.getRoomNo()) + "\"}", device.getHotelId());
        return new RoomPairCodeView(device.getId(),
                room == null ? null : room.getRoomNo(),
                device.getDeviceNo(), code, expiresAt);
    }

    @Override
    public RoomDeviceView update(Long deviceId, UpdateRoomDeviceRequest request) {
        StaffPrincipal staff = StaffContext.requireSuperAdmin();
        RoomDevice device = requireDevice(deviceId);
        StaffContext.requireHotelAccess(device.getHotelId());

        LambdaUpdateWrapper<RoomDevice> update = new LambdaUpdateWrapper<RoomDevice>()
                .eq(RoomDevice::getId, deviceId);
        boolean changed = false;
        if (request.name() != null) {
            update.set(RoomDevice::getName, request.name().trim());
            changed = true;
        }
        if (request.status() != null) {
            if (request.status() == STATUS_NORMAL && !StringUtils.hasText(device.getTokenHash())) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "设备尚未配对，不能直接启用");
            }
            update.set(RoomDevice::getStatus, request.status());
            changed = true;
        }
        if (changed) {
            roomDeviceMapper.update(null, update);
            auditStaff(staff, "ROOM_DEVICE_UPDATE", deviceId,
                    "{\"status\":" + request.status() + "}", device.getHotelId());
        }
        Room room = roomMapper.selectById(device.getRoomId());
        return toView(roomDeviceMapper.selectById(deviceId), room);
    }

    @Override
    public void revoke(Long deviceId) {
        StaffPrincipal staff = StaffContext.requireSuperAdmin();
        RoomDevice device = requireDevice(deviceId);
        StaffContext.requireHotelAccess(device.getHotelId());

        roomDeviceMapper.update(null, new LambdaUpdateWrapper<RoomDevice>()
                .eq(RoomDevice::getId, deviceId)
                .set(RoomDevice::getTokenHash, null)
                .set(RoomDevice::getPairCodeHash, null)
                .set(RoomDevice::getPairCodeExpiresAt, null)
                .set(RoomDevice::getPairedAt, null)
                .set(RoomDevice::getLastSeenAt, null)
                .set(RoomDevice::getStatus, STATUS_UNPAIRED));
        log.info("解绑房间设备: deviceId={}, deviceNo={}", deviceId, device.getDeviceNo());
        auditStaff(staff, "ROOM_DEVICE_REVOKE", deviceId,
                "{\"deviceNo\":\"" + device.getDeviceNo() + "\"}", device.getHotelId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RoomPairResult pair(PairRoomDeviceRequest request, String clientIp) {
        String ip = StringUtils.hasText(clientIp) ? clientIp : "unknown";
        checkPairRate(ip);

        String code = request.code().trim();
        String hash = sha256(code);
        RoomDevice device = roomDeviceMapper.selectOne(new LambdaQueryWrapper<RoomDevice>()
                .eq(RoomDevice::getPairCodeHash, hash));
        LocalDateTime now = LocalDateTime.now();
        if (device == null
                || device.getPairCodeExpiresAt() == null
                || device.getPairCodeExpiresAt().isBefore(now)
                || Integer.valueOf(STATUS_DISABLED).equals(device.getStatus())) {
            recordPairFailure(ip);
            throw new BusinessException(ResultCode.PARAM_ERROR, "配对码无效或已过期");
        }

        String token = newToken();
        int rows = roomDeviceMapper.update(null, new LambdaUpdateWrapper<RoomDevice>()
                .eq(RoomDevice::getId, device.getId())
                .eq(RoomDevice::getPairCodeHash, hash)
                .set(RoomDevice::getTokenHash, sha256(token))
                .set(RoomDevice::getPairedAt, now)
                .set(RoomDevice::getStatus, STATUS_NORMAL)
                .set(RoomDevice::getPairCodeHash, null)
                .set(RoomDevice::getPairCodeExpiresAt, null));
        if (rows == 0) {
            recordPairFailure(ip);
            throw new BusinessException(ResultCode.PARAM_ERROR, "配对码已被使用，请重新生成");
        }
        clearPairFailure(ip);

        Room room = roomMapper.selectById(device.getRoomId());
        log.info("房间设备配对成功: deviceId={}, deviceNo={}, ip={}", device.getId(), device.getDeviceNo(), ip);
        auditDevice("ROOM_DEVICE_PAIRED", device,
                "{\"ip\":\"" + ip + "\",\"deviceInfo\":"
                        + quote(request.deviceInfo()) + "}");
        return new RoomPairResult(token, device.getId(), device.getDeviceNo(),
                device.getRoomId(), room == null ? null : room.getRoomNo());
    }

    @Override
    public RoomStatusView status() {
        RoomDevicePrincipal principal = RoomDeviceContext.require();
        touchLastSeen(principal.deviceId());

        GuestStay stay = guestStayMapper.selectOne(new LambdaQueryWrapper<GuestStay>()
                .eq(GuestStay::getRoomId, principal.roomId())
                .eq(GuestStay::getStatus, STAY_IN_HOUSE)
                .orderByDesc(GuestStay::getId)
                .last("LIMIT 1"));

        String guestName = null;
        if (stay != null) {
            Guest guest = guestMapper.selectById(stay.getGuestId());
            guestName = guest == null ? null : guest.getDisplayName();
        }
        return new RoomStatusView(stay != null, principal.roomId(), principal.roomNo(),
                principal.deviceNo(), guestName,
                stay == null ? null : stay.getId(), LocalDateTime.now());
    }

    @Override
    public RoomDevicePrincipal authenticate(String token) {
        if (!StringUtils.hasText(token)) {
            return null;
        }
        RoomDevice device = roomDeviceMapper.selectOne(new LambdaQueryWrapper<RoomDevice>()
                .eq(RoomDevice::getTokenHash, sha256(token)));
        if (device == null || !Integer.valueOf(STATUS_NORMAL).equals(device.getStatus())) {
            return null;
        }
        Room room = roomMapper.selectById(device.getRoomId());
        if (room == null) {
            return null;
        }
        return new RoomDevicePrincipal(device.getId(), device.getHotelId(),
                device.getRoomId(), device.getDeviceNo(), room.getRoomNo());
    }

    private void touchLastSeen(Long deviceId) {
        String key = SEEN_KEY_PREFIX + deviceId;
        boolean update = true;
        try {
            update = !Boolean.TRUE.equals(redisTemplate.hasKey(key));
        } catch (Exception e) {
            log.warn("检查设备在线节流失败，回退为直接更新: {}", e.getMessage());
        }
        if (!update) {
            return;
        }
        roomDeviceMapper.update(null, new LambdaUpdateWrapper<RoomDevice>()
                .eq(RoomDevice::getId, deviceId)
                .set(RoomDevice::getLastSeenAt, LocalDateTime.now()));
        try {
            redisTemplate.opsForValue().set(key, "1", Duration.ofMinutes(1));
        } catch (Exception e) {
            log.warn("写入设备在线节流标记失败: {}", e.getMessage());
        }
    }

    private void checkPairRate(String ip) {
        try {
            String value = redisTemplate.opsForValue().get(PAIR_FAIL_KEY_PREFIX + ip);
            if (value != null && Integer.parseInt(value) >= PAIR_FAIL_LIMIT) {
                throw new BusinessException(ResultCode.TOO_MANY_REQUESTS, "配对尝试过于频繁，请 5 分钟后再试");
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("读取配对失败计数失败: {}", e.getMessage());
        }
    }

    private void recordPairFailure(String ip) {
        try {
            String key = PAIR_FAIL_KEY_PREFIX + ip;
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redisTemplate.expire(key, Duration.ofMinutes(5));
            }
        } catch (Exception e) {
            log.warn("记录配对失败次数失败: {}", e.getMessage());
        }
    }

    private void clearPairFailure(String ip) {
        try {
            redisTemplate.delete(PAIR_FAIL_KEY_PREFIX + ip);
        } catch (Exception e) {
            log.warn("清除配对失败计数失败: {}", e.getMessage());
        }
    }

    private RoomDevice requireDevice(Long deviceId) {
        if (deviceId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "设备 ID 不能为空");
        }
        RoomDevice device = roomDeviceMapper.selectById(deviceId);
        if (device == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "房间设备不存在");
        }
        return device;
    }

    private RoomDeviceView toView(RoomDevice device, Room room) {
        boolean online = device.getLastSeenAt() != null
                && device.getLastSeenAt().isAfter(LocalDateTime.now().minus(ONLINE_WINDOW));
        String label = switch (device.getStatus() == null ? STATUS_UNPAIRED : device.getStatus()) {
            case STATUS_NORMAL -> "正常";
            case STATUS_DISABLED -> "停用";
            default -> "未配对";
        };
        return new RoomDeviceView(device.getId(), device.getHotelId(), device.getRoomId(),
                room == null ? null : room.getRoomNo(),
                room == null ? null : room.getFloor(),
                device.getDeviceNo(), device.getDeviceType(), device.getName(),
                device.getStatus(), label, online, device.getLastSeenAt(),
                device.getFirmwareVersion(), device.getPairedAt(),
                device.getPairCodeExpiresAt());
    }

    private String normalizeType(String type) {
        if (!StringUtils.hasText(type)) {
            return TYPE_TABLET;
        }
        String normalized = type.trim().toUpperCase(Locale.ROOT);
        if (!DEVICE_TYPES.contains(normalized)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "设备类型只能是 TABLET / VOICE / TERMINAL");
        }
        return normalized;
    }

    private boolean inFloorRange(String floor, int from, int to) {
        try {
            int value = Integer.parseInt(floor);
            return value >= from && value <= to;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private int numericRoomNo(String roomNo) {
        try {
            return Integer.parseInt(roomNo);
        } catch (Exception e) {
            return Integer.MAX_VALUE;
        }
    }

    private String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return TOKEN_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "哈希算法不可用");
        }
    }

    private String quote(String value) {
        try {
            return value == null ? "null" : objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "null";
        }
    }

    private void auditStaff(StaffPrincipal staff, String action, Long deviceId,
                            String detailJson, Long hotelId) {
        audit(staff.staffId(), "STAFF", action, deviceId, detailJson, hotelId);
    }

    private void auditDevice(String action, RoomDevice device, String detailJson) {
        audit(device.getId(), "ROOM_DEVICE", action, device.getId(), detailJson, device.getHotelId());
    }

    private void audit(Long actorId, String actorType, String action, Long deviceId,
                       String detailJson, Long hotelId) {
        try {
            AuditLog logEntry = new AuditLog();
            logEntry.setHotelId(hotelId);
            logEntry.setActorId(actorId);
            logEntry.setActorType(actorType);
            logEntry.setAction(action);
            logEntry.setTargetType("ROOM_DEVICE");
            logEntry.setTargetId(deviceId == null ? null : String.valueOf(deviceId));
            logEntry.setDetailJson(detailJson);
            logEntry.setCreatedAt(LocalDateTime.now());
            auditLogMapper.insert(logEntry);
        } catch (Exception e) {
            log.error("写入设备审计日志失败: action={}, deviceId={}", action, deviceId, e);
        }
    }
}
