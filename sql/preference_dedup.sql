-- 偏好语义去重：标准键 + 内容向量 + 疑似重复标记
-- 适用已有数据库；全新数据库直接用 db/schema.sql 即可。

ALTER TABLE guest_preference
    ADD COLUMN canonical_key VARCHAR(160) NULL COMMENT '标准键，用于精确去重' AFTER content,
    ADD COLUMN content_embedding JSON NULL COMMENT '内容向量' AFTER canonical_key,
    ADD COLUMN embedding_model VARCHAR(64) NULL AFTER content_embedding,
    ADD COLUMN embedding_version VARCHAR(64) NULL AFTER embedding_model,
    ADD KEY idx_pref_canonical (guest_id, canonical_key, status);

ALTER TABLE guest_insight_candidate
    ADD COLUMN canonical_key VARCHAR(160) NULL COMMENT '标准键，用于精确去重' AFTER content,
    ADD COLUMN duplicate_of BIGINT NULL COMMENT '疑似重复的正式偏好 ID' AFTER canonical_key,
    ADD COLUMN duplicate_score DECIMAL(5,4) NULL COMMENT '向量相似度' AFTER duplicate_of,
    ADD COLUMN duplicate_status VARCHAR(16) NOT NULL DEFAULT 'NONE'
        COMMENT 'NONE/SUSPECT/CONFLICT/DUPLICATE/MERGED' AFTER duplicate_score,
    ADD COLUMN duplicate_reason VARCHAR(32) NULL AFTER duplicate_status,
    ADD KEY idx_candidate_canonical (guest_id, canonical_key, status);
