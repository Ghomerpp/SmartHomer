-- 手机号哈希：用于按手机号查找老住客，不存明文
ALTER TABLE guest
    ADD COLUMN phone_hash CHAR(64) NULL COMMENT '手机号 SHA-256' AFTER id_card_last4;

CREATE INDEX idx_guest_phone ON guest (hotel_id, phone_hash);
