CREATE TABLE IF NOT EXISTS menu (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    hotel_id    BIGINT       NOT NULL,
    name        VARCHAR(128) NOT NULL COMMENT '菜单名称',
    description VARCHAR(512) NULL COMMENT '菜单说明',
    menu_type   VARCHAR(32)  NOT NULL DEFAULT 'GENERAL' COMMENT 'BUFFET/CHINESE/ROOM_SERVICE/GENERAL',
    status      TINYINT      NOT NULL DEFAULT 1 COMMENT '1-上架 0-下架',
    sort_order  INT          NOT NULL DEFAULT 0,
    created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_menu_hotel (hotel_id, status, sort_order),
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
