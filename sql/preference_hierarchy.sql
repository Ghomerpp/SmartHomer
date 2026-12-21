-- 偏好上下位关系：虾 ⊂ 海鲜 ⊂ 海产品
-- 用于候选去重时标记 GENERALIZATION / SPECIALIZATION

ALTER TABLE guest_insight_candidate
    ADD COLUMN duplicate_relation VARCHAR(24) NULL
        COMMENT 'NONE/SAME/SPECIALIZATION/GENERALIZATION/CONFLICT' AFTER duplicate_reason;

CREATE TABLE IF NOT EXISTS preference_ontology (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    child_term  VARCHAR(64) NOT NULL COMMENT '下位词，如 虾',
    parent_term VARCHAR(64) NOT NULL COMMENT '上位词，如 海鲜',
    status      TINYINT     NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
    created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_ontology_child_parent (child_term, parent_term),
    KEY idx_ontology_child (child_term, status),
    KEY idx_ontology_parent (parent_term, status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '偏好词上下位关系';

INSERT INTO preference_ontology (child_term, parent_term, status) VALUES
    ('虾', '海鲜', 1),
    ('蟹', '海鲜', 1),
    ('贝类', '海鲜', 1),
    ('鱼', '海鲜', 1),
    ('海鲜', '海产品', 1),
    ('花生', '坚果', 1),
    ('坚果', '食物', 1)
AS new
ON DUPLICATE KEY UPDATE status = new.status;
