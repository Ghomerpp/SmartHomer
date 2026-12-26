package com.smarthome.ai.dto.resp.menu;

import java.util.List;

public record MenuQueryResult(
        int total,
        List<MenuDishView> items) {
}
