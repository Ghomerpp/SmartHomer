package com.smarthome.ai.service.impl.menu;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.dto.resp.menu.MenuDishView;
import com.smarthome.ai.dto.resp.menu.MenuQueryResult;
import com.smarthome.ai.entity.menu.Menu;
import com.smarthome.ai.entity.menu.MenuCategory;
import com.smarthome.ai.entity.menu.MenuItem;
import com.smarthome.ai.mapper.menu.MenuCategoryMapper;
import com.smarthome.ai.mapper.menu.MenuItemMapper;
import com.smarthome.ai.mapper.menu.MenuMapper;
import com.smarthome.ai.service.menu.MenuQueryService;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class MenuQueryServiceImpl implements MenuQueryService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final int DEFAULT_LIMIT = 30;
    private static final int MAX_LIMIT = 50;
    private static final int STATUS_ON = 1;
    private static final int STATUS_SOLD_OUT = 2;

    private static final Map<String, Integer> WEEKDAY_MAP = Map.ofEntries(
            Map.entry("周一", 1), Map.entry("星期一", 1), Map.entry("礼拜一", 1),
            Map.entry("周二", 2), Map.entry("星期二", 2), Map.entry("礼拜二", 2),
            Map.entry("周三", 3), Map.entry("星期三", 3), Map.entry("礼拜三", 3),
            Map.entry("周四", 4), Map.entry("星期四", 4), Map.entry("礼拜四", 4),
            Map.entry("周五", 5), Map.entry("星期五", 5), Map.entry("礼拜五", 5),
            Map.entry("周六", 6), Map.entry("星期六", 6), Map.entry("礼拜六", 6),
            Map.entry("周日", 7), Map.entry("星期日", 7), Map.entry("星期天", 7),
            Map.entry("周天", 7), Map.entry("礼拜日", 7), Map.entry("礼拜天", 7));

    private static final Map<Integer, String> WEEKDAY_LABELS = Map.of(
            1, "周一", 2, "周二", 3, "周三", 4, "周四",
            5, "周五", 6, "周六", 7, "周日");

    private final MenuMapper menuMapper;
    private final MenuCategoryMapper categoryMapper;
    private final MenuItemMapper itemMapper;

    public MenuQueryServiceImpl(MenuMapper menuMapper,
                                MenuCategoryMapper categoryMapper,
                                MenuItemMapper itemMapper) {
        this.menuMapper = menuMapper;
        this.categoryMapper = categoryMapper;
        this.itemMapper = itemMapper;
    }

    @Override
    public MenuQueryResult query(Long hotelId, String weekday, String meal, String category,
                                 String keyword, int limit) {
        if (hotelId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "hotelId 不能为空");
        }
        int safeLimit = limit <= 0 ? DEFAULT_LIMIT : Math.min(limit, MAX_LIMIT);
        String keywordText = trimToNull(keyword);
        String keywordLower = keywordText == null ? null : keywordText.toLowerCase(Locale.ROOT);
        String categoryFilter = trimToNull(category);
        String mealFilter = normalizeMeal(meal);

        Integer weekdayFilter = parseWeekday(weekday);
        if (weekdayFilter == null && keywordText == null) {
            weekdayFilter = todayWeekday();
        }

        List<Menu> menus = menuMapper.selectList(new LambdaQueryWrapper<Menu>()
                .eq(Menu::getHotelId, hotelId)
                .eq(Menu::getStatus, 1)
                .eq(weekdayFilter != null, Menu::getWeekday, weekdayFilter)
                .orderByAsc(Menu::getSortOrder)
                .orderByAsc(Menu::getId));
        if (menus.isEmpty()) {
            return new MenuQueryResult(0, List.of());
        }

        List<MenuDishView> results = new ArrayList<>();
        for (Menu menu : menus) {
            List<MenuCategory> categories = categoryMapper.selectList(
                    new LambdaQueryWrapper<MenuCategory>()
                            .eq(MenuCategory::getMenuId, menu.getId())
                            .eq(MenuCategory::getStatus, 1));
            Map<Long, String> categoryNames = new HashMap<>();
            for (MenuCategory itemCategory : categories) {
                categoryNames.put(itemCategory.getId(), itemCategory.getName());
            }
            LambdaQueryWrapper<MenuItem> itemWrapper = new LambdaQueryWrapper<MenuItem>()
                    .eq(MenuItem::getMenuId, menu.getId())
                    .in(MenuItem::getStatus, STATUS_ON, STATUS_SOLD_OUT)
                    .orderByAsc(MenuItem::getSortOrder)
                    .orderByAsc(MenuItem::getId);
            if (mealFilter != null) {
                itemWrapper.like(MenuItem::getMealPeriods, mealFilter);
            }
            List<MenuItem> items = itemMapper.selectList(itemWrapper);
            for (MenuItem item : items) {
                if (item.getCategoryId() != null && !categoryNames.containsKey(item.getCategoryId())) {
                    continue;
                }
                String categoryName = item.getCategoryId() == null
                        ? "其他" : categoryNames.get(item.getCategoryId());
                if (categoryFilter != null && !containsIgnoreCase(categoryName, categoryFilter)) {
                    continue;
                }
                if (keywordLower != null && !matchesKeyword(item, categoryName, keywordLower)) {
                    continue;
                }
                boolean hasImage = StringUtils.hasText(item.getImageUrl());
                results.add(new MenuDishView(
                        menu.getId(),
                        menu.getName(),
                        menu.getWeekday(),
                        menu.getWeekday() == null ? null : WEEKDAY_LABELS.get(menu.getWeekday()),
                        item.getCategoryId(),
                        categoryName,
                        item.getName(),
                        item.getPrice(),
                        item.getUnit(),
                        item.getTags(),
                        item.getMealPeriods(),
                        hasImage ? item.getImageUrl() : null,
                        hasImage,
                        item.getStatus(),
                        item.getStatus() != null && item.getStatus() == STATUS_SOLD_OUT ? "售罄" : "在售"));
            }
        }

        if (keywordLower != null) {
            results.sort(Comparator
                    .comparingInt((MenuDishView view) -> keywordScore(view, keywordLower))
                    .thenComparing(view -> !view.hasImage())
                    .thenComparing(view -> view.weekday() == null ? 99 : view.weekday())
                    .thenComparing(MenuDishView::menuId)
                    .thenComparing(MenuDishView::name));
        }
        int total = results.size();
        if (results.size() > safeLimit) {
            results = new ArrayList<>(results.subList(0, safeLimit));
        }
        return new MenuQueryResult(total, results);
    }

    private Integer parseWeekday(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        String text = value.trim().toLowerCase(Locale.ROOT);
        if (text.equals("today") || text.contains("今天") || text.contains("今日")) {
            return todayWeekday();
        }
        if (WEEKDAY_MAP.containsKey(text)) {
            return WEEKDAY_MAP.get(text);
        }
        if (text.matches("[1-7]")) {
            return Integer.parseInt(text);
        }
        throw new BusinessException(ResultCode.PARAM_ERROR,
                "weekday 参数应为 今天/today、周一至周日或 1-7");
    }

    private int todayWeekday() {
        return LocalDate.now(ZONE).getDayOfWeek().getValue();
    }

    private String normalizeMeal(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        String text = value.trim();
        if (text.contains("早")) {
            return "早餐";
        }
        if (text.contains("午") || text.contains("中")) {
            return "午餐";
        }
        if (text.contains("晚")) {
            return "晚餐";
        }
        return text;
    }

    private boolean matchesKeyword(MenuItem item, String categoryName, String keywordLower) {
        return containsIgnoreCase(item.getName(), keywordLower)
                || containsIgnoreCase(item.getTags(), keywordLower)
                || containsIgnoreCase(categoryName, keywordLower);
    }

    private boolean containsIgnoreCase(String value, String keywordLower) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(keywordLower);
    }

    private int keywordScore(MenuDishView view, String keywordLower) {
        String name = view.name() == null ? "" : view.name().toLowerCase(Locale.ROOT);
        if (name.equals(keywordLower)) {
            return 0;
        }
        if (name.startsWith(keywordLower)) {
            return 1;
        }
        if (name.contains(keywordLower)) {
            return 2;
        }
        String category = view.categoryName() == null ? "" : view.categoryName().toLowerCase(Locale.ROOT);
        if (category.contains(keywordLower)) {
            return 3;
        }
        return 4;
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
