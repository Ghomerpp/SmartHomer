package com.smarthome.ai.dto.resp.menu;

import java.util.List;

public record MenuDetailView(
        MenuView menu,
        List<CategoryWithItems> categories) {

    public record CategoryWithItems(
            Long id,
            String name,
            Integer sortOrder,
            List<MenuItemView> items) {
    }
}
