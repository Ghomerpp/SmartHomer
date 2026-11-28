-- 智能设备归属房间：房间助手后续按 room_id 限制可控设备
ALTER TABLE device
    ADD COLUMN room_id BIGINT NULL COMMENT '所属房间，NULL=未绑定' AFTER room;

CREATE INDEX idx_device_room ON device (room_id);

ALTER TABLE device
    ADD CONSTRAINT fk_device_room FOREIGN KEY (room_id) REFERENCES room (id);
