package com.smarthome.ai.dto.resp.preference;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PreferenceCandidateView(
        Long id,
        Long stayId,
        Long guestId,
        String category,
        String content,
        String canonicalKey,
        BigDecimal confidence,
        String sensitivity,
        String evidenceJson,
        String sourceType,
        String status,
        boolean guestConfirmed,
        LocalDateTime guestConfirmedAt,
        Long reviewedBy,
        LocalDateTime reviewedAt,
        String reviewNote,
        String duplicateStatus,
        Long duplicateOf,
        BigDecimal duplicateScore,
        String duplicateReason,
        String duplicateRelation,
        String duplicateContent,
        String duplicateCategory,
        LocalDateTime createdAt) {
}
