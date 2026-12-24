package com.smarthome.ai.service.preference;

import com.smarthome.ai.entity.preference.GuestPreference;

import java.math.BigDecimal;

/**
 * 住客偏好去重：标准键精确判重 + 内容向量语义判重。
 */
public interface PreferenceDedupService {

    String STATUS_NONE = "NONE";
    String STATUS_SUSPECT = "SUSPECT";
    String STATUS_CONFLICT = "CONFLICT";
    String STATUS_DUPLICATE = "DUPLICATE";
    String STATUS_CANDIDATE_DUPLICATE = "CANDIDATE_DUPLICATE";

    /**
     * 对新偏好做去重检查。只返回判定结果，不落库、不自动合并。
     */
    DuplicateMatch check(Long guestId, String category, String sensitivity,
                         String content, String canonicalKey);

    /**
     * 补全标准键和内容向量，不写数据库。
     */
    void fill(GuestPreference preference);

    /**
     * 内容变更后强制重算向量，不写数据库。
     */
    void refresh(GuestPreference preference);

    /**
     * 存量偏好缺少向量时补齐并写库。
     */
    void ensureEmbedding(GuestPreference preference);

    String canonicalize(String category, String content, String canonicalKey);

    record DuplicateMatch(String status,
                          Long duplicateOf,
                          BigDecimal score,
                          String reason,
                          String relation,
                          String targetContent,
                          String targetCategory,
                          String targetSensitivity) {

        public static DuplicateMatch none() {
            return new DuplicateMatch(STATUS_NONE, null, null, null, null, null, null, null);
        }

        public boolean isDuplicate() {
            return STATUS_DUPLICATE.equals(status)
                    || STATUS_CANDIDATE_DUPLICATE.equals(status)
                    || STATUS_SUSPECT.equals(status)
                    || STATUS_CONFLICT.equals(status);
        }
    }
}
