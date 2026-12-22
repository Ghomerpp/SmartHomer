-- 房间清洁请求：住客通过房间 AI 请求清洁后进入待清洁列表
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
    started_at   DATETIME(3)  NULL,
    completed_at DATETIME(3)  NULL,
    handled_by   BIGINT       NULL,
    created_at   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_cleaning_status_time (status, requested_at),
    KEY idx_cleaning_room_status (room_id, status),
    KEY idx_cleaning_hotel_status (hotel_id, status, requested_at),
    CONSTRAINT fk_cleaning_hotel FOREIGN KEY (hotel_id) REFERENCES hotel (id),
    CONSTRAINT fk_cleaning_room FOREIGN KEY (room_id) REFERENCES room (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '房间清洁请求';
