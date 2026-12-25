-- 大模型智能家居控制平台 —— 初始化表结构
-- MySQL 8.0+，字符集统一 utf8mb4
-- 执行：mysql -u root -p < schema.sql

SET NAMES utf8mb4;

CREATE DATABASE IF NOT EXISTS smart_home
    DEFAULT CHARACTER SET utf8mb4
    DEFAULT COLLATE utf8mb4_0900_ai_ci;

USE smart_home;

-- ============================================================
-- 用户：第一版只做本地单用户，后续接登录体系
-- ============================================================
CREATE TABLE IF NOT EXISTS app_user (
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    username     VARCHAR(64)  NOT NULL COMMENT '登录名',
    display_name VARCHAR(64)  NOT NULL COMMENT '显示名',
    status       TINYINT      NOT NULL DEFAULT 1 COMMENT '1-正常 0-禁用',
    created_at   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_username (username)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '用户';

-- ============================================================
-- 会话：一次“新建对话”对应一条记录
-- session_id 是对外暴露的会话标识，和主键 id 分开
-- ============================================================
CREATE TABLE IF NOT EXISTS chat_session (
    id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    session_id     VARCHAR(64)  NOT NULL COMMENT '对外会话ID（UUID）',
    user_id        BIGINT       NOT NULL COMMENT '所属用户',
    persona        VARCHAR(32)  NOT NULL DEFAULT 'home' COMMENT '身份：home/general/...',
    title          VARCHAR(128) NOT NULL DEFAULT '新对话' COMMENT '会话标题',
    status         TINYINT      NOT NULL DEFAULT 1 COMMENT '1-进行中 0-已结束',
    pinned         TINYINT      NOT NULL DEFAULT 0 COMMENT '1-置顶 0-普通',
    guest_stay_id  BIGINT       NULL COMMENT '关联入住记录',
    last_active_at DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '最后活跃时间',
    created_at     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_session_id (session_id),
    KEY idx_user_active (user_id, last_active_at),
    KEY idx_session_stay (guest_stay_id),
    CONSTRAINT fk_session_user FOREIGN KEY (user_id) REFERENCES app_user (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '对话会话';

-- ============================================================
-- 消息：短期记忆 + 审计
-- ============================================================
CREATE TABLE IF NOT EXISTS chat_message (
    id                BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    session_id        VARCHAR(64) NOT NULL COMMENT '所属会话',
    role              VARCHAR(16) NOT NULL COMMENT 'system/user/assistant/tool',
    content           MEDIUMTEXT  NULL COMMENT '文本内容',
    tool_calls        JSON        NULL COMMENT 'assistant 发起的工具调用',
    tool_call_id      VARCHAR(64) NULL COMMENT 'tool 消息对应的调用ID',
    model             VARCHAR(64) NULL COMMENT '产出该消息的模型',
    prompt_tokens     INT         NULL COMMENT '输入 token',
    completion_tokens INT         NULL COMMENT '输出 token',
    created_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_session_created (session_id, created_at),
    CONSTRAINT fk_message_session FOREIGN KEY (session_id)
        REFERENCES chat_session (session_id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '对话消息';

-- ============================================================
-- 设备：Home Assistant 实体的本地映射，补充别名/房间/能力
-- 设备状态不落库，实时以 HA / MQTT 为准
-- ============================================================
CREATE TABLE IF NOT EXISTS device (
    id                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id           BIGINT       NOT NULL COMMENT '所属用户',
    entity_id         VARCHAR(128) NOT NULL COMMENT 'HA entity_id，如 light.living_ceiling',
    friendly_name     VARCHAR(128) NOT NULL COMMENT 'HA 显示名',
    domain            VARCHAR(32)  NOT NULL COMMENT 'light/switch/cover/climate',
    room              VARCHAR(64)  NULL COMMENT '房间',
    aliases           VARCHAR(512) NULL COMMENT '别名，英文逗号分隔，如：客厅灯,主灯,顶灯',
    capabilities      JSON         NULL COMMENT '能力，如 supported_color_modes',
    enabled           TINYINT      NOT NULL DEFAULT 1 COMMENT '1-启用 0-停用',
    available         TINYINT      NOT NULL DEFAULT 1 COMMENT 'HA中是否存在 1-是 0-否',
    last_seen_at      DATETIME(3)  NULL COMMENT '最后一次在HA中出现',
    vector_status     TINYINT      NOT NULL DEFAULT 0 COMMENT '0-待索引 1-已索引 2-失败',
    vector_updated_at DATETIME(3)  NULL COMMENT '最近一次向量索引时间',
    created_at        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_entity (user_id, entity_id),
    KEY idx_user_domain (user_id, domain),
    CONSTRAINT fk_device_user FOREIGN KEY (user_id) REFERENCES app_user (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '设备';

-- ============================================================
-- 场景：几千条历史场景统一放这里
-- actions 是 JSON 数组，按顺序执行
-- 例：[{"device_name":"客厅主灯","power":"off"},
--      {"device_name":"客厅窗帘","position":0}]
-- ============================================================
CREATE TABLE IF NOT EXISTS scene (
    id                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id           BIGINT       NOT NULL COMMENT '所属用户',
    name              VARCHAR(64)  NOT NULL COMMENT '场景名，如睡眠模式',
    description       VARCHAR(512) NULL COMMENT '场景说明，用于向量化',
    aliases           VARCHAR(512) NULL COMMENT '同义说法，英文逗号分隔，如：睡觉,晚安,要睡了',
    room              VARCHAR(64)  NULL COMMENT '适用房间',
    actions           JSON         NOT NULL COMMENT '动作列表',
    risk_level        TINYINT      NOT NULL DEFAULT 0 COMMENT '0-普通 1-高危需二次确认',
    enabled           TINYINT      NOT NULL DEFAULT 1 COMMENT '1-启用 0-停用',
    source_type       VARCHAR(16)  NOT NULL DEFAULT 'manual' COMMENT 'manual/import/history/seed',
    external_id       VARCHAR(64)  NULL COMMENT '外部系统ID，导入幂等用',
    vector_status     TINYINT      NOT NULL DEFAULT 0 COMMENT '0-待索引 1-已索引 2-失败',
    embedding_version VARCHAR(32)  NULL COMMENT '向量模型版本，换模型后据此重建',
    created_at        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_name (user_id, name),
    UNIQUE KEY uk_user_external (user_id, external_id),
    KEY idx_user_enabled (user_id, enabled),
    CONSTRAINT fk_scene_user FOREIGN KEY (user_id) REFERENCES app_user (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '场景';

-- ============================================================
-- 长期记忆：用户偏好、事实、历史摘要
-- 向量本身存向量库，这里只存原文和索引状态
-- ============================================================
CREATE TABLE IF NOT EXISTS user_memory (
    id                BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id           BIGINT      NOT NULL COMMENT '所属用户',
    source_session_id VARCHAR(64) NULL COMMENT '来源会话',
    memory_type       VARCHAR(32) NOT NULL COMMENT 'preference/fact/summary',
    content           TEXT        NOT NULL COMMENT '记忆内容',
    importance        TINYINT     NOT NULL DEFAULT 0 COMMENT '重要度 0-9',
    vector_status     TINYINT     NOT NULL DEFAULT 0 COMMENT '0-待索引 1-已索引 2-失败',
    embedding_version VARCHAR(32) NULL COMMENT '向量模型版本',
    created_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_user_type (user_id, memory_type),
    CONSTRAINT fk_memory_user FOREIGN KEY (user_id) REFERENCES app_user (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '长期记忆';

-- 第一版本地用户
INSERT INTO app_user (id, username, display_name)
VALUES (1, 'local', '本地用户') AS new
ON DUPLICATE KEY UPDATE display_name = new.display_name;

-- ============================================================
-- 知识库：按租户/身份/用途分组的文档集合
-- ============================================================
CREATE TABLE IF NOT EXISTS knowledge_base (
    id                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    tenant_id         VARCHAR(64)  NOT NULL DEFAULT 'local' COMMENT '租户/酒店ID',
    owner_user_id     BIGINT       NOT NULL COMMENT '创建者',
    name              VARCHAR(128) NOT NULL COMMENT '知识库名称',
    persona           VARCHAR(32)  NOT NULL DEFAULT 'home' COMMENT '身份：home/hotel/general',
    description       VARCHAR(512) NULL COMMENT '说明',
    visibility        VARCHAR(16)  NOT NULL DEFAULT 'PRIVATE' COMMENT 'PRIVATE/TENANT/PUBLIC',
    embedding_model   VARCHAR(64)  NULL COMMENT 'embedding模型',
    embedding_version VARCHAR(64)  NULL COMMENT '向量索引版本',
    status            TINYINT      NOT NULL DEFAULT 1 COMMENT '1-启用 0-停用',
    created_at        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_name (tenant_id, name),
    KEY idx_tenant_persona (tenant_id, persona),
    CONSTRAINT fk_kb_user FOREIGN KEY (owner_user_id) REFERENCES app_user (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '知识库';

-- ============================================================
-- 知识文档：上传的文件、存储位置、处理状态
-- ============================================================
CREATE TABLE IF NOT EXISTS knowledge_document (
    id                     BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    knowledge_base_id      BIGINT       NOT NULL COMMENT '所属知识库',
    tenant_id              VARCHAR(64)  NOT NULL DEFAULT 'local' COMMENT '租户ID',
    owner_user_id          BIGINT       NOT NULL COMMENT '上传者',
    title                  VARCHAR(255) NOT NULL COMMENT '文档标题',
    description            VARCHAR(512) NULL COMMENT '描述',
    file_name              VARCHAR(255) NOT NULL COMMENT '原始文件名',
    storage_type           VARCHAR(16)  NOT NULL DEFAULT 'LOCAL' COMMENT 'LOCAL/S3/MINIO',
    storage_path           VARCHAR(512) NOT NULL COMMENT '存储路径',
    mime_type              VARCHAR(128) NULL COMMENT 'MIME类型',
    file_size              BIGINT       NOT NULL DEFAULT 0 COMMENT '字节数',
    file_hash              CHAR(64)     NULL COMMENT 'SHA-256，用于去重',
    page_count             INT          NOT NULL DEFAULT 0 COMMENT '页数',
    chunk_count            INT          NOT NULL DEFAULT 0 COMMENT 'chunk数量',
    status                 VARCHAR(16)  NOT NULL DEFAULT 'UPLOADED' COMMENT 'UPLOADED/PROCESSING/READY/FAILED/DELETED',
    error_message          VARCHAR(1024) NULL COMMENT '失败原因',
    retry_count            INT          NOT NULL DEFAULT 0 COMMENT '重试次数',
    embedding_model        VARCHAR(64)  NULL COMMENT 'embedding模型',
    embedding_version      VARCHAR(64)  NULL COMMENT '向量索引版本',
    source_type            VARCHAR(16)  NOT NULL DEFAULT 'UPLOAD' COMMENT 'UPLOAD/URL/IMPORT',
    doc_type               VARCHAR(32)  NULL COMMENT 'MANUAL/FAQ/POLICY/HOTEL_RULES',
    language               VARCHAR(16)  NULL COMMENT 'zh/en',
    tags                   VARCHAR(512) NULL COMMENT '标签，逗号分隔',
    processing_started_at  DATETIME(3)  NULL COMMENT '开始处理时间',
    processing_finished_at DATETIME(3)  NULL COMMENT '处理完成时间',
    created_at             DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at             DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_kb_file_hash (knowledge_base_id, file_hash),
    KEY idx_doc_kb_status (knowledge_base_id, status),
    KEY idx_doc_tenant (tenant_id),
    KEY idx_doc_owner (owner_user_id),
    CONSTRAINT fk_doc_kb FOREIGN KEY (knowledge_base_id) REFERENCES knowledge_base (id),
    CONSTRAINT fk_doc_user FOREIGN KEY (owner_user_id) REFERENCES app_user (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '知识文档';

-- ============================================================
-- 知识切块：文档切分后的文本块，向量本身存向量库
-- ============================================================
CREATE TABLE IF NOT EXISTS knowledge_chunk (
    id                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    document_id       BIGINT       NOT NULL COMMENT '所属文档',
    knowledge_base_id BIGINT       NOT NULL COMMENT '冗余知识库ID',
    tenant_id         VARCHAR(64)  NOT NULL DEFAULT 'local' COMMENT '冗余租户ID',
    chunk_index       INT          NOT NULL COMMENT '文档内顺序',
    content           MEDIUMTEXT   NOT NULL COMMENT 'chunk原文',
    char_count        INT          NOT NULL DEFAULT 0 COMMENT '字符数',
    token_count       INT          NOT NULL DEFAULT 0 COMMENT 'token数',
    page_no           INT          NULL COMMENT '页码',
    section           VARCHAR(255) NULL COMMENT '章节/标题',
    metadata          JSON         NULL COMMENT '额外元数据',
    vector_id         VARCHAR(128) NULL COMMENT '向量库ID',
    embedding_version VARCHAR(64)  NULL COMMENT '向量索引版本',
    created_at        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_doc_chunk (document_id, chunk_index),
    KEY idx_chunk_kb_tenant (knowledge_base_id, tenant_id),
    KEY idx_chunk_vector (vector_id),
    CONSTRAINT fk_chunk_doc FOREIGN KEY (document_id) REFERENCES knowledge_document (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '知识切块';

-- ============================================================
-- 知识任务：异步处理队列，上传/删除/重建先落任务再执行
-- 解决 MySQL 与向量库无法放进同一个事务的问题
-- ============================================================
CREATE TABLE IF NOT EXISTS knowledge_task (
    id                BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    task_type         VARCHAR(16)   NOT NULL COMMENT 'INGEST/DELETE/REINDEX',
    document_id       BIGINT        NOT NULL COMMENT '目标文档',
    knowledge_base_id BIGINT        NULL COMMENT '冗余知识库ID',
    tenant_id         VARCHAR(64)   NOT NULL DEFAULT 'local' COMMENT '冗余租户ID',
    status            VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PROCESSING/DONE/FAILED/CANCELED',
    attempts          INT           NOT NULL DEFAULT 0 COMMENT '已尝试次数',
    max_attempts      INT           NOT NULL DEFAULT 5 COMMENT '最大尝试次数',
    next_retry_at     DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '下次可执行时间',
    locked_by         VARCHAR(64)   NULL COMMENT '领取该任务的 Worker',
    locked_until      DATETIME(3)   NULL COMMENT '领取锁过期时间，用于回收崩溃任务',
    last_error        VARCHAR(1024) NULL COMMENT '最近一次失败原因',
    finished_at       DATETIME(3)   NULL COMMENT '完成时间',
    created_at        DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at        DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_task_poll (status, next_retry_at),
    KEY idx_task_doc (document_id, task_type, status),
    CONSTRAINT fk_task_doc FOREIGN KEY (document_id) REFERENCES knowledge_document (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '知识库异步任务';

-- 本地默认知识库
INSERT INTO knowledge_base
    (tenant_id, owner_user_id, name, persona, description, visibility, embedding_model, embedding_version, status)
VALUES
    ('local', 1, '默认知识库', 'home', '本地上传的知识文档', 'PRIVATE', 'embedding-2', 'embedding-2-v1', 1) AS new
ON DUPLICATE KEY UPDATE embedding_model = new.embedding_model;

-- ============================================================
-- 酒店 / 员工 / 住客 / 会员 / 入住 / 偏好
-- ============================================================

CREATE TABLE IF NOT EXISTS hotel (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    code       VARCHAR(32)  NOT NULL COMMENT '酒店编码',
    name       VARCHAR(128) NOT NULL COMMENT '酒店名称',
    status     TINYINT      NOT NULL DEFAULT 1 COMMENT '1-启用 0-停用',
    created_at DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_hotel_code (code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '酒店';

CREATE TABLE IF NOT EXISTS room (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    hotel_id   BIGINT      NOT NULL,
    room_no    VARCHAR(32) NOT NULL COMMENT '房间号',
    floor      VARCHAR(16) NULL COMMENT '楼层',
    room_type  VARCHAR(32) NULL COMMENT '房型',
    cleaning   TINYINT     NOT NULL DEFAULT 0 COMMENT '1-待清洁/清洁中 0-干净',
    status     TINYINT     NOT NULL DEFAULT 1 COMMENT '1-可用 0-停用',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_room_no (hotel_id, room_no),
    CONSTRAINT fk_room_hotel FOREIGN KEY (hotel_id) REFERENCES hotel (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '房间';

CREATE TABLE IF NOT EXISTS room_cleaning_request (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    hotel_id     BIGINT       NOT NULL,
    room_id      BIGINT       NOT NULL,
    stay_id      BIGINT       NULL,
    guest_id     BIGINT       NULL,
    source       VARCHAR(16)  NOT NULL DEFAULT 'GUEST' COMMENT 'GUEST/STAFF',
    status       VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/IN_PROGRESS/DONE/CANCELED',
    note         VARCHAR(255) NULL,
    requested_at DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    scheduled_at DATETIME(3)  NULL COMMENT '预约清洁时间，NULL=立即',
    started_at   DATETIME(3)  NULL,
    completed_at DATETIME(3)  NULL,
    handled_by   BIGINT       NULL,
    created_at   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_cleaning_status_time (status, requested_at),
    KEY idx_cleaning_schedule (status, scheduled_at),
    KEY idx_cleaning_room_status (room_id, status),
    KEY idx_cleaning_hotel_status (hotel_id, status, requested_at),
    CONSTRAINT fk_cleaning_hotel FOREIGN KEY (hotel_id) REFERENCES hotel (id),
    CONSTRAINT fk_cleaning_room FOREIGN KEY (room_id) REFERENCES room (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '房间清洁请求';

CREATE TABLE IF NOT EXISTS staff_user (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    hotel_id      BIGINT       NULL COMMENT '所属酒店；空表示集团/超级管理员',
    username      VARCHAR(64)  NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    display_name  VARCHAR(64)  NOT NULL,
    role          VARCHAR(32)  NOT NULL COMMENT 'SUPER_ADMIN / FRONT_DESK',
    status        TINYINT      NOT NULL DEFAULT 1,
    last_login_at DATETIME(3)  NULL,
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_staff_username (username),
    KEY idx_staff_hotel (hotel_id),
    CONSTRAINT fk_staff_hotel FOREIGN KEY (hotel_id) REFERENCES hotel (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '酒店员工账号';

CREATE TABLE IF NOT EXISTS guest (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    hotel_id           BIGINT       NOT NULL,
    member_no          VARCHAR(64)  NULL COMMENT '会员号',
    id_card_hash       CHAR(64)     NULL COMMENT '身份证号哈希，用于查找',
    id_card_encrypted  VARBINARY(512) NULL COMMENT '身份证号密文',
    id_card_last4      CHAR(4)      NULL COMMENT '身份证后四位，用于脱敏展示',
    display_name       VARCHAR(64)  NULL COMMENT '姓名',
    phone_encrypted    VARBINARY(512) NULL COMMENT '手机号密文',
    birthday           DATE         NULL,
    gender             VARCHAR(8)   NULL,
    consent_status     TINYINT      NOT NULL DEFAULT 0 COMMENT '0-未同意 1-已同意',
    created_at         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_guest_member (hotel_id, member_no),
    UNIQUE KEY uk_guest_id_card (hotel_id, id_card_hash),
    CONSTRAINT fk_guest_hotel FOREIGN KEY (hotel_id) REFERENCES hotel (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '住客';

CREATE TABLE IF NOT EXISTS guest_membership (
    id              BIGINT      NOT NULL AUTO_INCREMENT,
    guest_id        BIGINT      NOT NULL,
    vip_level       TINYINT     NOT NULL DEFAULT 0 COMMENT '0-普通 1-金卡 2-白金 3-钻石',
    points_balance  INT         NOT NULL DEFAULT 0,
    tier_started_at DATETIME(3) NULL,
    benefits_json   JSON        NULL,
    status          TINYINT     NOT NULL DEFAULT 1,
    created_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_membership_guest (guest_id),
    CONSTRAINT fk_membership_guest FOREIGN KEY (guest_id) REFERENCES guest (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '住客会员信息';

CREATE TABLE IF NOT EXISTS guest_stay (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    hotel_id       BIGINT      NOT NULL,
    guest_id       BIGINT      NOT NULL,
    room_id        BIGINT      NOT NULL,
    reservation_id VARCHAR(64) NULL COMMENT 'PMS 预订号',
    check_in_at    DATETIME(3) NOT NULL,
    check_out_at   DATETIME(3) NULL,
    status         VARCHAR(16) NOT NULL DEFAULT 'IN_HOUSE' COMMENT 'BOOKED/IN_HOUSE/CHECKED_OUT/CANCELED',
    check_in_by    BIGINT      NULL COMMENT '办理入住的前台员工',
    created_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_stay_guest (guest_id, check_in_at),
    KEY idx_stay_room (room_id, status),
    KEY idx_stay_hotel (hotel_id, status),
    CONSTRAINT fk_stay_guest FOREIGN KEY (guest_id) REFERENCES guest (id),
    CONSTRAINT fk_stay_room FOREIGN KEY (room_id) REFERENCES room (id),
    CONSTRAINT fk_stay_hotel FOREIGN KEY (hotel_id) REFERENCES hotel (id),
    CONSTRAINT fk_stay_staff FOREIGN KEY (check_in_by) REFERENCES staff_user (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '入住记录';

CREATE TABLE IF NOT EXISTS points_transaction (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    hotel_id      BIGINT       NOT NULL,
    guest_id      BIGINT       NOT NULL,
    stay_id       BIGINT       NULL,
    change_amount INT          NOT NULL COMMENT '正数增加，负数扣减',
    balance_after INT          NOT NULL,
    reason        VARCHAR(128) NOT NULL,
    operator_id   BIGINT       NULL,
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_points_guest (guest_id, created_at),
    CONSTRAINT fk_points_guest FOREIGN KEY (guest_id) REFERENCES guest (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '积分流水';

CREATE TABLE IF NOT EXISTS guest_insight_candidate (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    hotel_id           BIGINT       NOT NULL,
    guest_id           BIGINT       NOT NULL,
    stay_id            BIGINT       NOT NULL,
    category           VARCHAR(64)  NULL,
    content            TEXT         NOT NULL,
    canonical_key      VARCHAR(160) NULL COMMENT '标准键，用于精确去重',
    duplicate_of       BIGINT       NULL COMMENT '疑似重复的正式偏好 ID',
    duplicate_score    DECIMAL(5,4) NULL COMMENT '向量相似度',
    duplicate_status   VARCHAR(16)  NOT NULL DEFAULT 'NONE' COMMENT 'NONE/SUSPECT/CONFLICT/DUPLICATE/MERGED',
    duplicate_reason   VARCHAR(32)  NULL,
    duplicate_relation VARCHAR(24)  NULL COMMENT 'NONE/SAME/SPECIALIZATION/GENERALIZATION/CONFLICT',
    confidence         DECIMAL(5,4) NOT NULL DEFAULT 0.0000,
    sensitivity        VARCHAR(16)  NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/SENSITIVE/HIGH',
    evidence_json      JSON         NULL,
    source_type        VARCHAR(16)  NOT NULL DEFAULT 'CHAT' COMMENT 'CHAT/VOICE/STAFF/PMS',
    source_message_ids VARCHAR(512) NULL,
    status             VARCHAR(24)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/AUTO_APPROVED/APPROVED/REJECTED/CONFLICT/GUEST_CONFIRMED/MERGED',
    guest_confirmed    TINYINT      NOT NULL DEFAULT 0 COMMENT '住客是否确认保存',
    guest_confirmed_at DATETIME(3)  NULL,
    reviewed_by        BIGINT       NULL,
    reviewed_at        DATETIME(3)  NULL,
    review_note        VARCHAR(512) NULL,
    created_at         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_candidate_stay (stay_id, status),
    KEY idx_candidate_status (status, sensitivity),
    KEY idx_candidate_canonical (guest_id, canonical_key, status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '偏好候选';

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

CREATE TABLE IF NOT EXISTS guest_preference (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    hotel_id       BIGINT       NOT NULL,
    guest_id       BIGINT       NOT NULL,
    stay_id        BIGINT       NULL COMMENT '空表示跨入住的长期偏好',
    category       VARCHAR(64)  NULL,
    content        TEXT         NOT NULL,
    canonical_key  VARCHAR(160) NULL COMMENT '标准键，用于精确去重',
    content_embedding JSON      NULL COMMENT '内容向量',
    embedding_model   VARCHAR(64) NULL,
    embedding_version VARCHAR(64) NULL,
    confidence     DECIMAL(5,4) NOT NULL DEFAULT 0.0000,
    sensitivity    VARCHAR(16)  NOT NULL DEFAULT 'NORMAL',
    evidence_json  JSON         NULL,
    source_type    VARCHAR(16)  NOT NULL DEFAULT 'CHAT',
    source_ref     VARCHAR(128) NULL,
    status         VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/ARCHIVED/DELETED',
    valid_from     DATETIME(3)  NULL,
    valid_to       DATETIME(3)  NULL,
    created_by     BIGINT       NULL,
    created_at     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_pref_guest (guest_id, status),
    KEY idx_pref_stay (stay_id),
    KEY idx_pref_canonical (guest_id, canonical_key, status),
    CONSTRAINT fk_pref_guest FOREIGN KEY (guest_id) REFERENCES guest (id),
    CONSTRAINT fk_pref_stay FOREIGN KEY (stay_id) REFERENCES guest_stay (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '住客偏好';

CREATE TABLE IF NOT EXISTS guest_preference_history (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    preference_id BIGINT      NOT NULL,
    guest_id      BIGINT      NOT NULL,
    stay_id       BIGINT      NULL,
    old_content   TEXT        NULL,
    new_content   TEXT        NULL,
    change_type   VARCHAR(16) NOT NULL COMMENT 'CREATE/UPDATE/DELETE/MERGE',
    changed_by    BIGINT      NULL,
    changed_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_pref_history_guest (guest_id, changed_at),
    CONSTRAINT fk_pref_history_pref FOREIGN KEY (preference_id) REFERENCES guest_preference (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '偏好变更历史';

CREATE TABLE IF NOT EXISTS guest_consent (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    hotel_id     BIGINT      NOT NULL,
    guest_id     BIGINT      NOT NULL,
    stay_id      BIGINT      NULL,
    consent_type VARCHAR(32) NOT NULL COMMENT 'PREFERENCE_STORAGE/VOICE_PROCESSING',
    granted      TINYINT     NOT NULL,
    granted_at   DATETIME(3) NULL,
    revoked_at   DATETIME(3) NULL,
    source       VARCHAR(16) NOT NULL DEFAULT 'VOICE' COMMENT 'VOICE/SCREEN/QR/STAFF',
    created_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_consent_guest (guest_id, consent_type),
    CONSTRAINT fk_consent_guest FOREIGN KEY (guest_id) REFERENCES guest (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '住客同意记录';

CREATE TABLE IF NOT EXISTS preference_extraction_job (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    hotel_id       BIGINT       NOT NULL,
    guest_id       BIGINT       NOT NULL,
    stay_id        BIGINT       NOT NULL,
    nights         INT          NOT NULL,
    status         VARCHAR(24)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/RUNNING/WAITING_REVIEW/DONE/FAILED',
    model          VARCHAR(64)  NULL,
    prompt_version VARCHAR(32)  NULL,
    attempts           INT          NOT NULL DEFAULT 0,
    last_error         VARCHAR(1024) NULL,
    confirmation_token VARCHAR(64)  NULL COMMENT '住客确认链接 Token',
    token_expires_at   DATETIME(3)  NULL,
    started_at         DATETIME(3)  NULL,
    finished_at        DATETIME(3)  NULL,
    created_at         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_extract_stay (stay_id),
    UNIQUE KEY uk_extract_token (confirmation_token),
    KEY idx_extract_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '偏好抽取任务';

CREATE TABLE IF NOT EXISTS stay_data_retention (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    hotel_id            BIGINT       NOT NULL,
    guest_id            BIGINT       NOT NULL,
    stay_id             BIGINT       NOT NULL,
    raw_retention_until DATETIME(3)  NOT NULL,
    status              VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PROCESSED/DELETED',
    processed_by        BIGINT       NULL,
    processed_at        DATETIME(3)  NULL,
    note                VARCHAR(512) NULL,
    created_at          DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at          DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_retention_stay (stay_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '原始数据保留策略';

CREATE TABLE IF NOT EXISTS audit_log (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    hotel_id    BIGINT      NULL,
    actor_id    BIGINT      NULL,
    actor_type  VARCHAR(16) NULL COMMENT 'STAFF/GUEST/SYSTEM',
    action      VARCHAR(64) NOT NULL,
    target_type VARCHAR(32) NULL,
    target_id   VARCHAR(64) NULL,
    detail_json JSON        NULL,
    ip          VARCHAR(64) NULL,
    created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_audit_time (created_at),
    KEY idx_audit_actor (actor_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '审计日志';

CREATE TABLE IF NOT EXISTS menu (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    hotel_id    BIGINT       NOT NULL,
    name        VARCHAR(128) NOT NULL COMMENT '菜单名称',
    description VARCHAR(512) NULL COMMENT '菜单说明',
    weekday     TINYINT      NULL COMMENT '1-7 周一至周日',
    menu_type   VARCHAR(32)  NOT NULL DEFAULT 'GENERAL' COMMENT 'BUFFET/CHINESE/ROOM_SERVICE/GENERAL',
    status      TINYINT      NOT NULL DEFAULT 1 COMMENT '1-上架 0-下架',
    sort_order  INT          NOT NULL DEFAULT 0,
    created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_menu_hotel (hotel_id, status, sort_order),
    KEY idx_menu_hotel_weekday (hotel_id, weekday, status),
    CONSTRAINT fk_menu_hotel FOREIGN KEY (hotel_id) REFERENCES hotel (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '电子菜单';

CREATE TABLE IF NOT EXISTS menu_category (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    menu_id    BIGINT      NOT NULL,
    name       VARCHAR(64) NOT NULL COMMENT '分类名称',
    status     TINYINT     NOT NULL DEFAULT 1 COMMENT '1-启用 0-停用',
    sort_order INT         NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_menu_category_menu (menu_id, status, sort_order),
    CONSTRAINT fk_menu_category_menu FOREIGN KEY (menu_id) REFERENCES menu (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '电子菜单分类';

CREATE TABLE IF NOT EXISTS menu_item (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    menu_id      BIGINT        NOT NULL,
    category_id  BIGINT        NULL,
    name         VARCHAR(128)  NOT NULL COMMENT '菜品名称',
    description  VARCHAR(512)  NULL COMMENT '菜品描述',
    price        DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '价格',
    unit         VARCHAR(16)   NOT NULL DEFAULT '份' COMMENT '单位',
    image_url    VARCHAR(512)  NULL COMMENT '图片 URL',
    tags         VARCHAR(255)  NULL COMMENT '标签，逗号分隔',
    status       TINYINT       NOT NULL DEFAULT 1 COMMENT '1-在售 0-下架 2-售罄',
    sort_order   INT           NOT NULL DEFAULT 0,
    meal_periods VARCHAR(128)  NULL COMMENT '餐段，逗号分隔',
    created_at   DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at   DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_menu_item_menu (menu_id, category_id, status, sort_order),
    CONSTRAINT fk_menu_item_menu FOREIGN KEY (menu_id) REFERENCES menu (id),
    CONSTRAINT fk_menu_item_category FOREIGN KEY (category_id) REFERENCES menu_category (id) ON DELETE SET NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '电子菜单菜品';

CREATE TABLE IF NOT EXISTS menu_image_generation_job (
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    hotel_id      BIGINT        NOT NULL,
    menu_item_id  BIGINT        NOT NULL,
    status        VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/RUNNING/DONE/FAILED',
    provider      VARCHAR(16)   NOT NULL DEFAULT 'DIFY' COMMENT 'DIFY',
    prompt        VARCHAR(2048) NULL COMMENT '生成图片的 Prompt',
    image_url     VARCHAR(512)  NULL COMMENT '生成后的本地图片地址',
    error_message VARCHAR(1024) NULL COMMENT '失败原因',
    requested_by  BIGINT        NULL COMMENT '发起员工 ID',
    started_at    DATETIME(3)   NULL,
    finished_at   DATETIME(3)   NULL,
    created_at    DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at    DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_menu_image_job_item (menu_item_id, status, id),
    KEY idx_menu_image_job_hotel (hotel_id, status),
    CONSTRAINT fk_menu_image_job_item FOREIGN KEY (menu_item_id) REFERENCES menu_item (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '菜品 AI 图片生成任务';

-- 本地开发用默认酒店和房间
INSERT INTO hotel (id, code, name, status) VALUES (1, 'LOCAL', '本地酒店', 1) AS new
ON DUPLICATE KEY UPDATE name = new.name;

INSERT INTO room (id, hotel_id, room_no, floor, status) VALUES (1, 1, '101', '1', 1) AS new
ON DUPLICATE KEY UPDATE room_no = new.room_no;
