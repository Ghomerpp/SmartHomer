ALTER TABLE menu
    ADD COLUMN weekday TINYINT NULL COMMENT '1-7 周一至周日' AFTER description;

ALTER TABLE menu
    ADD INDEX idx_menu_hotel_weekday (hotel_id, weekday, status);
