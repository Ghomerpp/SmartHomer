package com.smarthome.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.common.security.StaffContext;
import com.smarthome.ai.common.security.StaffPrincipal;
import com.smarthome.ai.dto.resp.CleaningRequestView;
import com.smarthome.ai.entity.Guest;
import com.smarthome.ai.entity.GuestStay;
import com.smarthome.ai.entity.Room;
import com.smarthome.ai.entity.RoomCleaningRequest;
import com.smarthome.ai.mapper.GuestMapper;
import com.smarthome.ai.mapper.GuestStayMapper;
import com.smarthome.ai.mapper.RoomCleaningRequestMapper;
import com.smarthome.ai.mapper.RoomMapper;
import com.smarthome.ai.service.CleaningService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class CleaningServiceImpl implements CleaningService {

    private static final Logger log = LoggerFactory.getLogger(CleaningServiceImpl.class);

    private static final String STAY_IN_HOUSE = "IN_HOUSE";
    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_DONE = "DONE";
    private static final String SOURCE_GUEST = "GUEST";
    private static final String SOURCE_STAFF = "STAFF";
    private static final String SOURCE_CHECKOUT = "CHECKOUT";
    private static final int NOTE_MAX_LENGTH = 255;
    private static final LocalTime SERVICE_START_TIME = LocalTime.of(8, 0);
    private static final LocalTime SERVICE_END_TIME = LocalTime.of(22, 0);
    private static final String SERVICE_HOURS_MESSAGE = "清洁服务时间为每天 08:00-22:00";

    private final RoomCleaningRequestMapper requestMapper;
    private final RoomMapper roomMapper;
    private final GuestStayMapper stayMapper;
    private final GuestMapper guestMapper;

    public CleaningServiceImpl(RoomCleaningRequestMapper requestMapper,
                               RoomMapper roomMapper,
                               GuestStayMapper stayMapper,
                               GuestMapper guestMapper) {
        this.requestMapper = requestMapper;
        this.roomMapper = roomMapper;
        this.stayMapper = stayMapper;
        this.guestMapper = guestMapper;
    }

    @Override
    @Transactional
    public CleaningRequestView requestForRoom(Long roomId, String source, String note,
                                              LocalDateTime scheduledAt) {
        if (roomId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "roomId 不能为空");
        }
        LocalDateTime now = LocalDateTime.now();
        if (scheduledAt != null) {
            if (scheduledAt.isBefore(now.minusMinutes(1))) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "预约清洁时间不能早于当前时间");
            }
            validateServiceTime(scheduledAt);
        }
        Room room = roomMapper.selectById(roomId);
        if (room == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "房间不存在");
        }

        GuestStay stay = stayMapper.selectOne(new LambdaQueryWrapper<GuestStay>()
                .eq(GuestStay::getRoomId, roomId)
                .eq(GuestStay::getStatus, STAY_IN_HOUSE)
                .orderByDesc(GuestStay::getId)
                .last("LIMIT 1"));
        if (stay == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "房间未入住，暂不能请求清洁");
        }

        RoomCleaningRequest existing = requestMapper.selectOne(new LambdaQueryWrapper<RoomCleaningRequest>()
                .eq(RoomCleaningRequest::getRoomId, roomId)
                .eq(RoomCleaningRequest::getStatus, STATUS_PENDING)
                .orderByDesc(RoomCleaningRequest::getId)
                .last("LIMIT 1"));
        if (existing != null) {
            LambdaUpdateWrapper<RoomCleaningRequest> update = new LambdaUpdateWrapper<RoomCleaningRequest>()
                    .eq(RoomCleaningRequest::getId, existing.getId());
            boolean changed = false;
            if (scheduledAt != null) {
                update.set(RoomCleaningRequest::getScheduledAt, scheduledAt);
                changed = true;
            }
            if (StringUtils.hasText(note)) {
                update.set(RoomCleaningRequest::getNote, truncate(note));
                changed = true;
            }
            if (changed) {
                requestMapper.update(null, update);
                existing = requestMapper.selectById(existing.getId());
            }
            markRoomCleaning(roomId, 1);
            return toView(existing, room, stay.getGuestId());
        }

        if (scheduledAt == null && !isWithinServiceTime(now)) {
            throw new BusinessException(ResultCode.PARAM_ERROR,
                    "当前不在清洁服务时间（每天 08:00-22:00），请预约 08:00 后的时间");
        }

        RoomCleaningRequest request = new RoomCleaningRequest();
        request.setHotelId(room.getHotelId());
        request.setRoomId(roomId);
        request.setStayId(stay.getId());
        request.setGuestId(stay.getGuestId());
        request.setSource(normalizeSource(source));
        request.setStatus(STATUS_PENDING);
        request.setNote(truncate(note));
        request.setRequestedAt(now);
        request.setScheduledAt(scheduledAt);
        requestMapper.insert(request);
        markRoomCleaning(roomId, 1);
        log.info("登记清洁请求: requestId={}, roomId={}, roomNo={}, source={}, scheduledAt={}",
                request.getId(), roomId, room.getRoomNo(), request.getSource(), scheduledAt);
        return toView(requestMapper.selectById(request.getId()), room, stay.getGuestId());
    }

    @Override
    @Transactional
    public CleaningRequestView requestForCheckout(Long roomId, Long stayId, Long guestId) {
        if (roomId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "roomId 不能为空");
        }
        Room room = roomMapper.selectById(roomId);
        if (room == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "房间不存在");
        }
        LocalDateTime now = LocalDateTime.now();

        RoomCleaningRequest existing = requestMapper.selectOne(new LambdaQueryWrapper<RoomCleaningRequest>()
                .eq(RoomCleaningRequest::getRoomId, roomId)
                .eq(RoomCleaningRequest::getStatus, STATUS_PENDING)
                .orderByDesc(RoomCleaningRequest::getId)
                .last("LIMIT 1"));
        Long requestId;
        if (existing != null) {
            requestMapper.update(null, new LambdaUpdateWrapper<RoomCleaningRequest>()
                    .eq(RoomCleaningRequest::getId, existing.getId())
                    .set(RoomCleaningRequest::getSource, SOURCE_CHECKOUT)
                    .set(RoomCleaningRequest::getStayId, stayId)
                    .set(RoomCleaningRequest::getGuestId, guestId)
                    .set(RoomCleaningRequest::getRequestedAt, now)
                    .set(RoomCleaningRequest::getScheduledAt, null));
            requestId = existing.getId();
        } else {
            RoomCleaningRequest request = new RoomCleaningRequest();
            request.setHotelId(room.getHotelId());
            request.setRoomId(roomId);
            request.setStayId(stayId);
            request.setGuestId(guestId);
            request.setSource(SOURCE_CHECKOUT);
            request.setStatus(STATUS_PENDING);
            request.setRequestedAt(now);
            requestMapper.insert(request);
            requestId = request.getId();
        }
        markRoomCleaning(roomId, 1);
        log.info("登记退房打扫请求: requestId={}, roomId={}, roomNo={}, stayId={}",
                requestId, roomId, room.getRoomNo(), stayId);
        return toView(requestMapper.selectById(requestId), room, guestId);
    }

    @Override
    public List<CleaningRequestView> listPending() {
        StaffPrincipal staff = StaffContext.requireStaff();
        LambdaQueryWrapper<RoomCleaningRequest> wrapper = new LambdaQueryWrapper<RoomCleaningRequest>()
                .eq(RoomCleaningRequest::getStatus, STATUS_PENDING)
                .orderByAsc(RoomCleaningRequest::getRequestedAt)
                .orderByAsc(RoomCleaningRequest::getId);
        if (staff.hotelId() != null) {
            wrapper.eq(RoomCleaningRequest::getHotelId, staff.hotelId());
        }
        List<RoomCleaningRequest> requests = requestMapper.selectList(wrapper);
        Map<Long, Room> rooms = new HashMap<>();
        Map<Long, Guest> guests = new HashMap<>();
        List<CleaningRequestView> views = new java.util.ArrayList<>(requests.stream().map(request -> {
            Room room = rooms.computeIfAbsent(request.getRoomId(), roomMapper::selectById);
            Guest guest = request.getGuestId() == null ? null
                    : guests.computeIfAbsent(request.getGuestId(), guestMapper::selectById);
            return toView(request, room, guest);
        }).toList());
        views.sort(Comparator
                .comparing((CleaningRequestView view) ->
                        view.scheduledAt() != null ? view.scheduledAt() : view.requestedAt())
                .thenComparing(CleaningRequestView::id));
        return views;
    }

    @Override
    @Transactional
    public CleaningRequestView complete(Long requestId) {
        StaffPrincipal staff = StaffContext.requireStaff();
        RoomCleaningRequest request = requestId == null ? null : requestMapper.selectById(requestId);
        if (request == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "清洁任务不存在");
        }
        StaffContext.requireHotelAccess(request.getHotelId());
        if (!STATUS_PENDING.equals(request.getStatus())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "该清洁任务已处理");
        }

        LocalDateTime now = LocalDateTime.now();
        requestMapper.update(null, new LambdaUpdateWrapper<RoomCleaningRequest>()
                .eq(RoomCleaningRequest::getId, requestId)
                .eq(RoomCleaningRequest::getStatus, STATUS_PENDING)
                .set(RoomCleaningRequest::getStatus, STATUS_DONE)
                .set(RoomCleaningRequest::getCompletedAt, now)
                .set(RoomCleaningRequest::getHandledBy, staff.staffId()));

        RoomCleaningRequest latest = requestMapper.selectById(requestId);
        if (latest != null && STATUS_PENDING.equals(latest.getStatus())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "该清洁任务已被其他清洁工处理");
        }

        Long remaining = requestMapper.selectCount(new LambdaQueryWrapper<RoomCleaningRequest>()
                .eq(RoomCleaningRequest::getRoomId, request.getRoomId())
                .eq(RoomCleaningRequest::getStatus, STATUS_PENDING));
        if (remaining == null || remaining == 0) {
            markRoomCleaning(request.getRoomId(), 0);
        }
        log.info("完成清洁任务: requestId={}, roomId={}, staffId={}",
                requestId, request.getRoomId(), staff.staffId());
        Room room = roomMapper.selectById(request.getRoomId());
        Guest guest = request.getGuestId() == null ? null : guestMapper.selectById(request.getGuestId());
        return toView(requestMapper.selectById(requestId), room, guest);
    }

    private void markRoomCleaning(Long roomId, int cleaning) {
        roomMapper.update(null, new LambdaUpdateWrapper<Room>()
                .eq(Room::getId, roomId)
                .set(Room::getCleaning, cleaning));
    }

    private void validateServiceTime(LocalDateTime time) {
        if (!isWithinServiceTime(time)) {
            throw new BusinessException(ResultCode.PARAM_ERROR,
                    SERVICE_HOURS_MESSAGE + "，请选择该时间段内的时间");
        }
    }

    private boolean isWithinServiceTime(LocalDateTime time) {
        LocalTime localTime = time.toLocalTime();
        return !localTime.isBefore(SERVICE_START_TIME) && !localTime.isAfter(SERVICE_END_TIME);
    }

    private CleaningRequestView toView(RoomCleaningRequest request, Room room, Long guestId) {
        Guest guest = guestId == null ? null : guestMapper.selectById(guestId);
        return toView(request, room, guest);
    }

    private CleaningRequestView toView(RoomCleaningRequest request, Room room, Guest guest) {
        return new CleaningRequestView(
                request.getId(),
                request.getRoomId(),
                room == null ? null : room.getRoomNo(),
                room == null ? null : room.getFloor(),
                room == null ? null : room.getRoomType(),
                request.getStayId(),
                request.getGuestId(),
                guest == null ? null : guest.getDisplayName(),
                request.getSource(),
                request.getStatus(),
                request.getNote(),
                request.getRequestedAt(),
                request.getScheduledAt(),
                request.getCompletedAt());
    }

    private String normalizeSource(String source) {
        if (!StringUtils.hasText(source)) {
            return SOURCE_GUEST;
        }
        String normalized = source.trim().toUpperCase(Locale.ROOT);
        if (SOURCE_STAFF.equals(normalized)) {
            return SOURCE_STAFF;
        }
        if (SOURCE_CHECKOUT.equals(normalized)) {
            return SOURCE_CHECKOUT;
        }
        return SOURCE_GUEST;
    }

    private String truncate(String note) {
        if (!StringUtils.hasText(note)) {
            return null;
        }
        String value = note.trim();
        return value.length() > NOTE_MAX_LENGTH ? value.substring(0, NOTE_MAX_LENGTH) : value;
    }
}
