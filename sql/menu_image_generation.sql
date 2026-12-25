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
