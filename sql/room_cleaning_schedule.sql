-- 清洁预约时间：scheduled_at 为空表示立即清洁
ALTER TABLE room_cleaning_request
    ADD COLUMN scheduled_at DATETIME(3) NULL COMMENT '预约清洁时间，NULL=立即' AFTER requested_at,
    ADD KEY idx_cleaning_schedule (status, scheduled_at);
