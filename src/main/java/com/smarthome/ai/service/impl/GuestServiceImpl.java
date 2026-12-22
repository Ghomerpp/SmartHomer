package com.smarthome.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.common.security.StaffContext;
import com.smarthome.ai.common.util.GuestIdentityHasher;
import com.smarthome.ai.config.GuestProperties;
import com.smarthome.ai.dto.req.CheckInRequest;
import com.smarthome.ai.dto.resp.GuestLookupView;
import com.smarthome.ai.dto.resp.GuestStayView;
import com.smarthome.ai.dto.resp.RoomView;
import com.smarthome.ai.entity.ChatSession;
import com.smarthome.ai.entity.Guest;
import com.smarthome.ai.entity.GuestConsent;
import com.smarthome.ai.entity.GuestMembership;
import com.smarthome.ai.entity.GuestStay;
import com.smarthome.ai.entity.Hotel;
import com.smarthome.ai.entity.PreferenceExtractionJob;
import com.smarthome.ai.entity.Room;
import com.smarthome.ai.entity.RoomCleaningRequest;
import com.smarthome.ai.entity.StayDataRetention;
import com.smarthome.ai.event.PreferenceJobCreatedEvent;
import com.smarthome.ai.mapper.ChatSessionMapper;
import com.smarthome.ai.mapper.GuestMapper;
import com.smarthome.ai.mapper.GuestMembershipMapper;
import com.smarthome.ai.mapper.GuestConsentMapper;
import com.smarthome.ai.mapper.GuestStayMapper;
import com.smarthome.ai.mapper.HotelMapper;
import com.smarthome.ai.mapper.PreferenceExtractionJobMapper;
import com.smarthome.ai.mapper.RoomCleaningRequestMapper;
import com.smarthome.ai.mapper.RoomMapper;
import com.smarthome.ai.mapper.StayDataRetentionMapper;
import com.smarthome.ai.service.ChatService;
import com.smarthome.ai.service.CleaningService;
import com.smarthome.ai.service.GuestService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Service
public class GuestServiceImpl implements GuestService {

    private static final Logger log = LoggerFactory.getLogger(GuestServiceImpl.class);

    private static final String STAY_IN_HOUSE = "IN_HOUSE";
    private static final String STAY_CHECKED_OUT = "CHECKED_OUT";
    private static final String CONSENT_PREFERENCE = "PREFERENCE_STORAGE";

    private final GuestMapper guestMapper;
    private final GuestMembershipMapper membershipMapper;
    private final GuestStayMapper stayMapper;
    private final GuestConsentMapper consentMapper;
    private final HotelMapper hotelMapper;
    private final RoomMapper roomMapper;
    private final RoomCleaningRequestMapper cleaningRequestMapper;
    private final StayDataRetentionMapper retentionMapper;
    private final PreferenceExtractionJobMapper extractionJobMapper;
    private final ChatSessionMapper chatSessionMapper;
    private final GuestIdentityHasher hasher;
    private final GuestProperties properties;
    private final ChatService chatService;
    private final CleaningService cleaningService;
    private final ApplicationEventPublisher eventPublisher;

    public GuestServiceImpl(GuestMapper guestMapper,
                            GuestMembershipMapper membershipMapper,
                            GuestStayMapper stayMapper,
                            GuestConsentMapper consentMapper,
                            HotelMapper hotelMapper,
                            RoomMapper roomMapper,
                            RoomCleaningRequestMapper cleaningRequestMapper,
                            StayDataRetentionMapper retentionMapper,
                            PreferenceExtractionJobMapper extractionJobMapper,
                            ChatSessionMapper chatSessionMapper,
                            GuestIdentityHasher hasher,
                            GuestProperties properties,
                            ChatService chatService,
                            CleaningService cleaningService,
                            ApplicationEventPublisher eventPublisher) {
        this.guestMapper = guestMapper;
        this.membershipMapper = membershipMapper;
        this.stayMapper = stayMapper;
        this.consentMapper = consentMapper;
        this.hotelMapper = hotelMapper;
        this.roomMapper = roomMapper;
        this.cleaningRequestMapper = cleaningRequestMapper;
        this.retentionMapper = retentionMapper;
        this.extractionJobMapper = extractionJobMapper;
        this.chatSessionMapper = chatSessionMapper;
        this.hasher = hasher;
        this.properties = properties;
        this.chatService = chatService;
        this.cleaningService = cleaningService;
        this.eventPublisher = eventPublisher;
    }

    @Override
    public GuestLookupView lookup(Long hotelId, String memberNo, String idCard) {
        if (hotelId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "hotelId 不能为空");
        }
        if (!StringUtils.hasText(memberNo) && !StringUtils.hasText(idCard)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "会员号或身份证号至少填一个");
        }

        Guest guest = findGuest(hotelId, memberNo, idCard);
        return guest == null ? null : toLookupView(guest);
    }

    @Override
    public GuestLookupView lookupByPhone(Long hotelId, String phone) {
        if (hotelId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "hotelId 不能为空");
        }
        if (!hasher.isValidPhone(phone)) {
            return null;
        }
        Guest guest = findGuestByPhone(hotelId, phone);
        return guest == null ? null : toLookupView(guest);
    }

    private GuestLookupView toLookupView(Guest guest) {
        GuestMembership membership = membershipMapper.selectOne(
                new LambdaQueryWrapper<GuestMembership>().eq(GuestMembership::getGuestId, guest.getId()));
        GuestStay stay = activeStay(guest.getId());
        Room room = stay == null ? null : roomMapper.selectById(stay.getRoomId());

        return new GuestLookupView(
                guest.getId(),
                guest.getDisplayName(),
                guest.getMemberNo(),
                guest.getIdCardLast4(),
                membership == null ? 0 : membership.getVipLevel(),
                membership == null ? 0 : membership.getPointsBalance(),
                stay == null ? null : stay.getId(),
                room == null ? null : room.getId(),
                room == null ? null : room.getRoomNo(),
                stay == null ? null : stay.getCheckInAt(),
                stay == null ? null : stay.getCheckOutAt());
    }

    @Override
    @Transactional
    public GuestStayView checkIn(CheckInRequest request) {
        if (request == null || request.hotelId() == null || request.roomId() == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "hotelId 和 roomId 不能为空");
        }
        if (!hasher.isValidPhone(request.phone())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "手机号格式不正确，应为 11 位数字");
        }
        boolean hasIdCard = StringUtils.hasText(request.idCard());
        if (hasIdCard && !hasher.isValidIdCard(request.idCard())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "身份证号至少 17 位，最后一位可以是 X");
        }

        Hotel hotel = hotelMapper.selectById(request.hotelId());
        if (hotel == null || hotel.getStatus() == null || hotel.getStatus() != 1) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "酒店不存在或已停用");
        }

        Room room = roomMapper.selectById(request.roomId());
        if (room == null || !request.hotelId().equals(room.getHotelId())
                || room.getStatus() == null || room.getStatus() != 1) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "房间不存在或不可用");
        }

        Long occupied = stayMapper.selectCount(new LambdaQueryWrapper<GuestStay>()
                .eq(GuestStay::getRoomId, room.getId())
                .eq(GuestStay::getStatus, STAY_IN_HOUSE));
        if (occupied != null && occupied > 0) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "该房间当前已有在住记录");
        }

        String phone = hasher.normalizePhone(request.phone());
        String idCard = hasIdCard ? hasher.normalize(request.idCard()) : null;
        String idCardLast4 = idCard == null ? null : hasher.last4(idCard);
        String phoneHash = hasher.hashPhone(phone);

        Guest byPhone = findGuestByPhone(request.hotelId(), phone);
        Guest byIdCard = hasIdCard ? findGuestByIdCard(request.hotelId(), idCard) : null;
        if (byPhone != null && byIdCard != null && !byPhone.getId().equals(byIdCard.getId())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "手机号与身份证号不匹配");
        }

        Guest guest = byPhone != null ? byPhone : byIdCard;
        boolean created = false;
        if (guest == null) {
            if (!hasIdCard) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "新住客需要填写身份证号");
            }
            guest = new Guest();
            guest.setHotelId(request.hotelId());
            guest.setMemberNo(phone + "-" + idCardLast4);
            guest.setPhoneHash(phoneHash);
            guest.setIdCardHash(hasher.hash(idCard));
            guest.setIdCardLast4(idCardLast4);
            guest.setDisplayName(trimToNull(request.displayName()));
            guest.setConsentStatus(Boolean.TRUE.equals(request.preferenceConsent()) ? 1 : 0);
            guestMapper.insert(guest);
            created = true;
        } else {
            if (hasIdCard && StringUtils.hasText(guest.getIdCardLast4())
                    && !guest.getIdCardLast4().equalsIgnoreCase(idCardLast4)) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "手机号与身份证后四位不匹配");
            }
            String effectiveLast4 = hasIdCard ? idCardLast4 : guest.getIdCardLast4();
            String memberNo = phone + (StringUtils.hasText(effectiveLast4) ? "-" + effectiveLast4 : "");
            ensureGuestIdentity(guest, request, phoneHash, memberNo, idCardLast4);
        }

        ensureMembership(guest.getId());
        saveConsent(request, guest.getId());

        LocalDateTime checkInAt = request.checkInAt() == null ? LocalDateTime.now() : request.checkInAt();
        GuestStay stay = new GuestStay();
        stay.setHotelId(request.hotelId());
        stay.setGuestId(guest.getId());
        stay.setRoomId(room.getId());
        stay.setReservationId(trimToNull(request.reservationId()));
        stay.setCheckInAt(checkInAt);
        stay.setCheckOutAt(request.checkOutAt());
        stay.setStatus(STAY_IN_HOUSE);
        stay.setCheckInBy(request.operatorId());
        stayMapper.insert(stay);

        int nights = nights(checkInAt, request.checkOutAt());
        log.info("办理入住: hotelId={}, roomId={}, guestId={}, stayId={}, guestCreated={}",
                request.hotelId(), room.getId(), guest.getId(), stay.getId(), created);
        return toStayView(stay, guest, room, nights, false, null);
    }

    @Override
    @Transactional
    public GuestStayView checkout(Long stayId, Long operatorId) {
        if (stayId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "stayId 不能为空");
        }
        GuestStay stay = stayMapper.selectById(stayId);
        if (stay == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "入住记录不存在");
        }
        StaffContext.requireHotelAccess(stay.getHotelId());

        boolean checkedOutNow = false;
        if (!STAY_CHECKED_OUT.equals(stay.getStatus())) {
            LocalDateTime now = LocalDateTime.now();
            stay.setCheckOutAt(now);
            stay.setStatus(STAY_CHECKED_OUT);
            stayMapper.update(null, new LambdaUpdateWrapper<GuestStay>()
                    .eq(GuestStay::getId, stayId)
                    .set(GuestStay::getCheckOutAt, now)
                    .set(GuestStay::getStatus, STAY_CHECKED_OUT));
            checkedOutNow = true;
        }
        if (checkedOutNow) {
            cleaningService.requestForCheckout(stay.getRoomId(), stayId, stay.getGuestId());
        }

        chatService.closeStaySession(stayId);

        StayDataRetention retention = ensureRetention(stay);
        int nights = nights(stay.getCheckInAt(), stay.getCheckOutAt());
        int totalNights = totalNightsForGuest(stay.getGuestId());

        boolean extractionScheduled = false;
        if (totalNights >= properties.getExtractMinNights()) {
            PreferenceExtractionJob job = extractionJobMapper.selectOne(
                    new LambdaQueryWrapper<PreferenceExtractionJob>()
                            .eq(PreferenceExtractionJob::getStayId, stayId));
            if (job == null) {
                job = new PreferenceExtractionJob();
                job.setHotelId(stay.getHotelId());
                job.setGuestId(stay.getGuestId());
                job.setStayId(stayId);
                job.setNights(totalNights);
                job.setStatus("PENDING");
                job.setAttempts(0);
                extractionJobMapper.insert(job);
                eventPublisher.publishEvent(new PreferenceJobCreatedEvent(
                        job.getId(), stayId, stay.getGuestId()));
            }
            extractionScheduled = true;
        }

        Guest guest = guestMapper.selectById(stay.getGuestId());
        Room room = roomMapper.selectById(stay.getRoomId());
        log.info("办理退房: stayId={}, nights={}, totalNights={}, extractionScheduled={}, operatorId={}",
                stayId, nights, totalNights, extractionScheduled, operatorId);
        return toStayView(stay, guest, room, nights, extractionScheduled,
                retention == null ? null : retention.getRawRetentionUntil());
    }

    @Override
    @Transactional
    public void bindSession(Long stayId, String sessionId) {
        StaffContext.requireStaff();
        GuestStay stay = stayMapper.selectById(stayId);
        if (stay == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "入住记录不存在");
        }
        StaffContext.requireHotelAccess(stay.getHotelId());
        if (!StringUtils.hasText(sessionId)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "sessionId 不能为空");
        }

        ChatSession session = chatSessionMapper.selectOne(new LambdaQueryWrapper<ChatSession>()
                .eq(ChatSession::getSessionId, sessionId.trim()));
        if (session == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "对话会话不存在");
        }
        if (session.getGuestStayId() != null && !stayId.equals(session.getGuestStayId())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "该会话已绑定其他入住记录");
        }

        chatSessionMapper.update(null, new LambdaUpdateWrapper<ChatSession>()
                .eq(ChatSession::getId, session.getId())
                .set(ChatSession::getGuestStayId, stayId));
        log.info("会话已绑定入住: sessionId={}, stayId={}", sessionId, stayId);
    }

    @Override
    public List<RoomView> listRooms(Long hotelId) {
        StaffContext.requireStaff();
        if (hotelId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "hotelId 不能为空");
        }
        StaffContext.requireHotelAccess(hotelId);

        List<Room> rooms = roomMapper.selectList(new LambdaQueryWrapper<Room>()
                .eq(Room::getHotelId, hotelId)
                .orderByAsc(Room::getRoomNo));
        List<RoomView> views = new ArrayList<>();
        for (Room room : rooms) {
            GuestStay active = stayMapper.selectOne(new LambdaQueryWrapper<GuestStay>()
                    .eq(GuestStay::getRoomId, room.getId())
                    .eq(GuestStay::getStatus, STAY_IN_HOUSE)
                    .orderByDesc(GuestStay::getId)
                    .last("LIMIT 1"));
            Guest guest = active == null ? null : guestMapper.selectById(active.getGuestId());

            String status;
            if (room.getStatus() == null || room.getStatus() != 1) {
                status = "DISABLED";
            } else if (room.getCleaning() != null && room.getCleaning() == 1) {
                status = "CLEANING";
            } else if (active != null) {
                status = "OCCUPIED";
            } else {
                status = "AVAILABLE";
            }
            boolean available = "AVAILABLE".equals(status);
            RoomCleaningRequest pending = null;
            if ("CLEANING".equals(status)) {
                pending = cleaningRequestMapper.selectOne(
                        new LambdaQueryWrapper<RoomCleaningRequest>()
                                .eq(RoomCleaningRequest::getRoomId, room.getId())
                                .eq(RoomCleaningRequest::getStatus, "PENDING")
                                .orderByDesc(RoomCleaningRequest::getId)
                                .last("LIMIT 1"));
            }

            views.add(new RoomView(room.getId(), room.getRoomNo(), room.getFloor(),
                    room.getRoomType(), status, available,
                    active == null ? null : active.getId(),
                    guest == null ? null : guest.getDisplayName(),
                    active == null ? null : active.getCheckInAt(),
                    active == null ? null : active.getCheckOutAt(),
                    pending == null ? null : pending.getSource(),
                    pending == null ? null : pending.getScheduledAt()));
        }
        return views;
    }

    private Guest findGuest(Long hotelId, String memberNo, String idCard) {
        Guest byMember = null;
        if (StringUtils.hasText(memberNo)) {
            byMember = guestMapper.selectOne(new LambdaQueryWrapper<Guest>()
                    .eq(Guest::getHotelId, hotelId)
                    .eq(Guest::getMemberNo, memberNo.trim()));
        }

        String hash = hasher.hash(idCard);
        Guest byIdCard = null;
        if (StringUtils.hasText(hash)) {
            byIdCard = guestMapper.selectOne(new LambdaQueryWrapper<Guest>()
                    .eq(Guest::getHotelId, hotelId)
                    .eq(Guest::getIdCardHash, hash));
        }

        if (byMember != null && byIdCard != null && !byMember.getId().equals(byIdCard.getId())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "会员号与身份证号不匹配");
        }
        return byMember != null ? byMember : byIdCard;
    }

    private Guest findGuestByPhone(Long hotelId, String phone) {
        String hash = hasher.hashPhone(phone);
        if (!StringUtils.hasText(hash)) {
            return null;
        }
        return guestMapper.selectOne(new LambdaQueryWrapper<Guest>()
                .eq(Guest::getHotelId, hotelId)
                .eq(Guest::getPhoneHash, hash)
                .last("LIMIT 1"));
    }

    private Guest findGuestByIdCard(Long hotelId, String idCard) {
        String hash = hasher.hash(idCard);
        if (!StringUtils.hasText(hash)) {
            return null;
        }
        return guestMapper.selectOne(new LambdaQueryWrapper<Guest>()
                .eq(Guest::getHotelId, hotelId)
                .eq(Guest::getIdCardHash, hash)
                .last("LIMIT 1"));
    }

    private void ensureGuestIdentity(Guest guest, CheckInRequest request,
                                     String phoneHash, String memberNo, String idCardLast4) {
        LambdaUpdateWrapper<Guest> update = new LambdaUpdateWrapper<Guest>()
                .eq(Guest::getId, guest.getId());
        boolean changed = false;

        if (!memberNo.equals(guest.getMemberNo())) {
            guest.setMemberNo(memberNo);
            update.set(Guest::getMemberNo, memberNo);
            changed = true;
        }
        if (!phoneHash.equals(guest.getPhoneHash())) {
            guest.setPhoneHash(phoneHash);
            update.set(Guest::getPhoneHash, phoneHash);
            changed = true;
        }
        if (idCardLast4 != null && !StringUtils.hasText(guest.getIdCardHash())) {
            guest.setIdCardHash(hasher.hash(request.idCard()));
            update.set(Guest::getIdCardHash, guest.getIdCardHash());
            changed = true;
        }
        if (idCardLast4 != null && !idCardLast4.equals(guest.getIdCardLast4())) {
            guest.setIdCardLast4(idCardLast4);
            update.set(Guest::getIdCardLast4, idCardLast4);
            changed = true;
        }
        if (!StringUtils.hasText(guest.getDisplayName()) && StringUtils.hasText(request.displayName())) {
            guest.setDisplayName(request.displayName().trim());
            update.set(Guest::getDisplayName, guest.getDisplayName());
            changed = true;
        }
        if (Boolean.TRUE.equals(request.preferenceConsent()) && !Integer.valueOf(1).equals(guest.getConsentStatus())) {
            guest.setConsentStatus(1);
            update.set(Guest::getConsentStatus, 1);
            changed = true;
        }
        if (changed) {
            guestMapper.update(null, update);
        }
    }

    private void ensureMembership(Long guestId) {
        GuestMembership membership = membershipMapper.selectOne(
                new LambdaQueryWrapper<GuestMembership>().eq(GuestMembership::getGuestId, guestId));
        if (membership != null) {
            return;
        }
        GuestMembership created = new GuestMembership();
        created.setGuestId(guestId);
        created.setVipLevel(0);
        created.setPointsBalance(0);
        created.setStatus(1);
        membershipMapper.insert(created);
    }

    private void saveConsent(CheckInRequest request, Long guestId) {
        GuestConsent consent = new GuestConsent();
        consent.setHotelId(request.hotelId());
        consent.setGuestId(guestId);
        consent.setConsentType(CONSENT_PREFERENCE);
        consent.setGranted(Boolean.TRUE.equals(request.preferenceConsent()) ? 1 : 0);
        consent.setGrantedAt(Boolean.TRUE.equals(request.preferenceConsent()) ? LocalDateTime.now() : null);
        consent.setSource("STAFF");
        consentMapper.insert(consent);
    }

    private StayDataRetention ensureRetention(GuestStay stay) {
        StayDataRetention retention = retentionMapper.selectOne(
                new LambdaQueryWrapper<StayDataRetention>()
                        .eq(StayDataRetention::getStayId, stay.getId()));
        if (retention != null) {
            return retention;
        }
        StayDataRetention created = new StayDataRetention();
        created.setHotelId(stay.getHotelId());
        created.setGuestId(stay.getGuestId());
        created.setStayId(stay.getId());
        created.setRawRetentionUntil(LocalDateTime.now().plusDays(properties.getRawRetentionDays()));
        created.setStatus("PENDING");
        retentionMapper.insert(created);
        return created;
    }

    private GuestStay activeStay(Long guestId) {
        return stayMapper.selectOne(new LambdaQueryWrapper<GuestStay>()
                .eq(GuestStay::getGuestId, guestId)
                .eq(GuestStay::getStatus, STAY_IN_HOUSE)
                .orderByDesc(GuestStay::getId)
                .last("LIMIT 1"));
    }

    private int nights(LocalDateTime checkInAt, LocalDateTime checkOutAt) {
        if (checkInAt == null || checkOutAt == null) {
            return 0;
        }
        long days = ChronoUnit.DAYS.between(checkInAt.toLocalDate(), checkOutAt.toLocalDate());
        return (int) Math.max(1, days);
    }

    /**
     * 住客累计住店晚数：跨多次入住累加，而不是只看单次入住。
     */
    private int totalNightsForGuest(Long guestId) {
        if (guestId == null) {
            return 0;
        }
        List<GuestStay> stays = stayMapper.selectList(new LambdaQueryWrapper<GuestStay>()
                .eq(GuestStay::getGuestId, guestId));
        if (stays == null || stays.isEmpty()) {
            return 0;
        }
        LocalDateTime now = LocalDateTime.now();
        int total = 0;
        for (GuestStay item : stays) {
            if (item.getCheckInAt() == null) {
                continue;
            }
            LocalDateTime end = item.getCheckOutAt() == null ? now : item.getCheckOutAt();
            total += nights(item.getCheckInAt(), end);
        }
        return total;
    }

    private GuestStayView toStayView(GuestStay stay, Guest guest, Room room,
                                     int nights, boolean extractionScheduled,
                                     LocalDateTime rawRetentionUntil) {
        return new GuestStayView(
                stay.getId(),
                stay.getGuestId(),
                guest == null ? null : guest.getDisplayName(),
                room == null ? null : room.getId(),
                room == null ? null : room.getRoomNo(),
                stay.getCheckInAt(),
                stay.getCheckOutAt(),
                stay.getStatus(),
                nights,
                extractionScheduled,
                rawRetentionUntil);
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
