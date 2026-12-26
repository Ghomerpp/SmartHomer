package com.smarthome.ai.service.menu;

import com.smarthome.ai.dto.resp.menu.MenuQueryResult;

public interface MenuQueryService {

    MenuQueryResult query(Long hotelId, String weekday, String meal, String category,
                          String keyword, int limit);
}
