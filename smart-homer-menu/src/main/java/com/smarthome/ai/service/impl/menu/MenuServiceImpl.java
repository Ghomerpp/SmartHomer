package com.smarthome.ai.service.impl.menu;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.dto.req.menu.MenuCategoryCreateRequest;
import com.smarthome.ai.dto.req.menu.MenuCategoryUpdateRequest;
import com.smarthome.ai.dto.req.menu.MenuCreateRequest;
import com.smarthome.ai.dto.req.menu.MenuItemCreateRequest;
import com.smarthome.ai.dto.req.menu.MenuItemUpdateRequest;
import com.smarthome.ai.dto.req.menu.MenuUpdateRequest;
import com.smarthome.ai.dto.resp.menu.MenuCategoryView;
import com.smarthome.ai.dto.resp.menu.MenuDetailView;
import com.smarthome.ai.dto.resp.menu.MenuItemView;
import com.smarthome.ai.dto.resp.menu.MenuView;
import com.smarthome.ai.entity.menu.Menu;
import com.smarthome.ai.entity.menu.MenuCategory;
import com.smarthome.ai.entity.menu.MenuItem;
import com.smarthome.ai.mapper.menu.MenuCategoryMapper;
import com.smarthome.ai.mapper.menu.MenuItemMapper;
import com.smarthome.ai.mapper.menu.MenuMapper;
import com.smarthome.ai.service.menu.MenuService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class MenuServiceImpl implements MenuService {

    private static final int STATUS_ENABLED = 1;
    private static final int STATUS_DISABLED = 0;
    private static final int ITEM_STATUS_ON = 1;
    private static final int ITEM_STATUS_OFF = 0;
    private static final int ITEM_STATUS_SOLD_OUT = 2;
    private static final String DEFAULT_MENU_TYPE = "GENERAL";
    private static final String DEFAULT_UNIT = "份";

    private final MenuMapper menuMapper;
    private final MenuCategoryMapper categoryMapper;
    private final MenuItemMapper itemMapper;

    public MenuServiceImpl(MenuMapper menuMapper,
                           MenuCategoryMapper categoryMapper,
                           MenuItemMapper itemMapper) {
        this.menuMapper = menuMapper;
        this.categoryMapper = categoryMapper;
        this.itemMapper = itemMapper;
    }

    @Override
    public List<MenuView> listPublicMenus(Long hotelId) {
        if (hotelId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "hotelId 不能为空");
        }
        List<Menu> menus = menuMapper.selectList(new LambdaQueryWrapper<Menu>()
                .eq(Menu::getHotelId, hotelId)
                .eq(Menu::getStatus, STATUS_ENABLED)
                .orderByAsc(Menu::getSortOrder)
                .orderByAsc(Menu::getId));
        return menus.stream().map(this::toMenuView).toList();
    }

    @Override
    public MenuDetailView getPublicMenu(Long menuId) {
        Menu menu = requireMenu(menuId);
        if (menu.getStatus() == null || menu.getStatus() != STATUS_ENABLED) {
            throw new BusinessException(ResultCode.NOT_FOUND, "菜单不存在或已下架");
        }
        List<MenuCategory> categories = categoryMapper.selectList(
                new LambdaQueryWrapper<MenuCategory>()
                        .eq(MenuCategory::getMenuId, menuId)
                        .eq(MenuCategory::getStatus, STATUS_ENABLED)
                        .orderByAsc(MenuCategory::getSortOrder)
                        .orderByAsc(MenuCategory::getId));
        List<MenuItem> items = itemMapper.selectList(new LambdaQueryWrapper<MenuItem>()
                .eq(MenuItem::getMenuId, menuId)
                .in(MenuItem::getStatus, ITEM_STATUS_ON, ITEM_STATUS_SOLD_OUT)
                .orderByAsc(MenuItem::getSortOrder)
                .orderByAsc(MenuItem::getId));
        Map<Long, String> categoryNames = new HashMap<>();
        for (MenuCategory category : categories) {
            categoryNames.put(category.getId(), category.getName());
        }
        Map<Long, List<MenuItemView>> grouped = new LinkedHashMap<>();
        for (MenuCategory category : categories) {
            grouped.put(category.getId(), new ArrayList<>());
        }
        List<MenuItemView> uncategorized = new ArrayList<>();
        for (MenuItem item : items) {
            MenuItemView view = toItemView(item, categoryNames.get(item.getCategoryId()), null);
            if (item.getCategoryId() != null && grouped.containsKey(item.getCategoryId())) {
                grouped.get(item.getCategoryId()).add(view);
            } else if (item.getCategoryId() == null) {
                uncategorized.add(view);
            }
        }
        List<MenuDetailView.CategoryWithItems> groups = new ArrayList<>();
        for (MenuCategory category : categories) {
            groups.add(new MenuDetailView.CategoryWithItems(
                    category.getId(), category.getName(), category.getSortOrder(),
                    grouped.getOrDefault(category.getId(), List.of())));
        }
        if (!uncategorized.isEmpty()) {
            groups.add(new MenuDetailView.CategoryWithItems(null, "其他", Integer.MAX_VALUE, uncategorized));
        }
        return new MenuDetailView(toMenuView(menu), groups);
    }

    @Override
    public List<MenuItemView> listPublicItems(Long menuId, Long categoryId, String keyword) {
        Menu menu = requireMenu(menuId);
        if (menu.getStatus() == null || menu.getStatus() != STATUS_ENABLED) {
            throw new BusinessException(ResultCode.NOT_FOUND, "菜单不存在或已下架");
        }
        List<MenuItem> items = itemMapper.selectList(buildItemQuery(menuId, categoryId, keyword)
                .in(MenuItem::getStatus, ITEM_STATUS_ON, ITEM_STATUS_SOLD_OUT));
        Map<Long, String> categoryNames = categoryNameMap(menuId);
        return items.stream()
                .map(item -> toItemView(item, categoryNames.get(item.getCategoryId()), null))
                .toList();
    }

    @Override
    public List<MenuView> listMenus(Long hotelId) {
        if (hotelId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "hotelId 不能为空");
        }
        List<Menu> menus = menuMapper.selectList(new LambdaQueryWrapper<Menu>()
                .eq(Menu::getHotelId, hotelId)
                .orderByAsc(Menu::getSortOrder)
                .orderByAsc(Menu::getId));
        return menus.stream().map(this::toMenuView).toList();
    }

    @Override
    public MenuView getMenu(Long menuId) {
        return toMenuView(requireMenu(menuId));
    }

    @Override
    @Transactional
    public MenuView createMenu(MenuCreateRequest request) {
        if (request == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "请求参数不能为空");
        }
        String name = requireName(request.name(), "菜单名称不能为空");
        if (name.length() > 128) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "菜单名称不能超过128个字符");
        }
        Menu menu = new Menu();
        menu.setHotelId(request.hotelId());
        menu.setName(name);
        menu.setDescription(trimToNull(request.description()));
        menu.setWeekday(request.weekday());
        menu.setMenuType(normalizeMenuType(request.menuType()));
        menu.setStatus(normalizeBinaryStatus(request.status(), STATUS_ENABLED));
        menu.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
        menuMapper.insert(menu);
        return toMenuView(menuMapper.selectById(menu.getId()));
    }

    @Override
    @Transactional
    public MenuView updateMenu(Long menuId, MenuUpdateRequest request) {
        requireMenu(menuId);
        if (request == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "请求参数不能为空");
        }
        LambdaUpdateWrapper<Menu> update = new LambdaUpdateWrapper<Menu>()
                .eq(Menu::getId, menuId);
        boolean changed = false;
        if (request.name() != null) {
            String name = requireName(request.name(), "菜单名称不能为空");
            if (name.length() > 128) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "菜单名称不能超过128个字符");
            }
            update.set(Menu::getName, name);
            changed = true;
        }
        if (request.description() != null) {
            update.set(Menu::getDescription, trimToNull(request.description()));
            changed = true;
        }
        if (request.weekday() != null) {
            update.set(Menu::getWeekday, request.weekday());
            changed = true;
        }
        if (request.menuType() != null) {
            update.set(Menu::getMenuType, normalizeMenuType(request.menuType()));
            changed = true;
        }
        if (request.status() != null) {
            update.set(Menu::getStatus, normalizeBinaryStatus(request.status(), STATUS_ENABLED));
            changed = true;
        }
        if (request.sortOrder() != null) {
            update.set(Menu::getSortOrder, request.sortOrder());
            changed = true;
        }
        if (changed) {
            update.set(Menu::getUpdatedAt, LocalDateTime.now());
            menuMapper.update(null, update);
        }
        return toMenuView(requireMenu(menuId));
    }

    @Override
    @Transactional
    public void deleteMenu(Long menuId) {
        requireMenu(menuId);
        itemMapper.delete(new LambdaQueryWrapper<MenuItem>().eq(MenuItem::getMenuId, menuId));
        categoryMapper.delete(new LambdaQueryWrapper<MenuCategory>().eq(MenuCategory::getMenuId, menuId));
        menuMapper.deleteById(menuId);
    }

    @Override
    public List<MenuCategoryView> listCategories(Long menuId) {
        requireMenu(menuId);
        List<MenuCategory> categories = categoryMapper.selectList(
                new LambdaQueryWrapper<MenuCategory>()
                        .eq(MenuCategory::getMenuId, menuId)
                        .orderByAsc(MenuCategory::getSortOrder)
                        .orderByAsc(MenuCategory::getId));
        return categories.stream().map(this::toCategoryView).toList();
    }

    @Override
    public MenuCategoryView getCategory(Long categoryId) {
        return toCategoryView(requireCategory(categoryId));
    }

    @Override
    @Transactional
    public MenuCategoryView createCategory(MenuCategoryCreateRequest request) {
        if (request == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "请求参数不能为空");
        }
        requireMenu(request.menuId());
        String name = requireName(request.name(), "分类名称不能为空");
        if (name.length() > 64) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "分类名称不能超过64个字符");
        }
        MenuCategory category = new MenuCategory();
        category.setMenuId(request.menuId());
        category.setName(name);
        category.setStatus(normalizeBinaryStatus(request.status(), STATUS_ENABLED));
        category.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
        categoryMapper.insert(category);
        return toCategoryView(categoryMapper.selectById(category.getId()));
    }

    @Override
    @Transactional
    public MenuCategoryView updateCategory(Long categoryId, MenuCategoryUpdateRequest request) {
        requireCategory(categoryId);
        if (request == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "请求参数不能为空");
        }
        LambdaUpdateWrapper<MenuCategory> update = new LambdaUpdateWrapper<MenuCategory>()
                .eq(MenuCategory::getId, categoryId);
        boolean changed = false;
        if (request.name() != null) {
            String name = requireName(request.name(), "分类名称不能为空");
            if (name.length() > 64) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "分类名称不能超过64个字符");
            }
            update.set(MenuCategory::getName, name);
            changed = true;
        }
        if (request.status() != null) {
            update.set(MenuCategory::getStatus, normalizeBinaryStatus(request.status(), STATUS_ENABLED));
            changed = true;
        }
        if (request.sortOrder() != null) {
            update.set(MenuCategory::getSortOrder, request.sortOrder());
            changed = true;
        }
        if (changed) {
            update.set(MenuCategory::getUpdatedAt, LocalDateTime.now());
            categoryMapper.update(null, update);
        }
        return toCategoryView(requireCategory(categoryId));
    }

    @Override
    @Transactional
    public void deleteCategory(Long categoryId) {
        MenuCategory category = requireCategory(categoryId);
        Long count = itemMapper.selectCount(new LambdaQueryWrapper<MenuItem>()
                .eq(MenuItem::getCategoryId, category.getId()));
        if (count != null && count > 0) {
            throw new BusinessException(ResultCode.PARAM_ERROR,
                    "该分类下还有菜品，请先移动或删除菜品");
        }
        categoryMapper.deleteById(category.getId());
    }

    @Override
    public List<MenuItemView> listItems(Long menuId, Long categoryId, String keyword) {
        requireMenu(menuId);
        List<MenuItem> items = itemMapper.selectList(
                buildItemQuery(menuId, categoryId, keyword));
        Map<Long, String> categoryNames = categoryNameMap(menuId);
        return items.stream()
                .map(item -> toItemView(item, categoryNames.get(item.getCategoryId()), null))
                .toList();
    }

    @Override
    public MenuItemView getItem(Long itemId) {
        MenuItem item = requireItem(itemId);
        MenuCategory category = item.getCategoryId() == null
                ? null : categoryMapper.selectById(item.getCategoryId());
        return toItemView(item, category == null ? null : category.getName(), null);
    }

    @Override
    @Transactional
    public MenuItemView createItem(MenuItemCreateRequest request) {
        if (request == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "请求参数不能为空");
        }
        requireMenu(request.menuId());
        Long categoryId = resolveCategoryForItem(request.menuId(), request.categoryId(), request.categoryName());
        int sortOrder = resolveCreateSortOrder(request.menuId(), categoryId, request.sortOrder());
        shiftItemSort(request.menuId(), categoryId, false, sortOrder, null, null, 1, null);
        MenuItem item = new MenuItem();
        item.setMenuId(request.menuId());
        item.setCategoryId(categoryId);
        item.setName(requireName(request.name(), "菜品名称不能为空"));
        if (item.getName().length() > 128) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "菜品名称不能超过128个字符");
        }
        item.setDescription(trimToNull(request.description()));
        item.setPrice(normalizePrice(request.price()));
        item.setUnit(normalizeUnit(request.unit()));
        item.setImageUrl(trimToNull(request.imageUrl()));
        item.setTags(trimToNull(request.tags()));
        item.setStatus(normalizeItemStatus(request.status(), ITEM_STATUS_ON));
        item.setSortOrder(sortOrder);
        item.setMealPeriods(trimToNull(request.mealPeriods()));
        itemMapper.insert(item);
        return getItem(item.getId());
    }

    @Override
    @Transactional
    public MenuItemView updateItem(Long itemId, MenuItemUpdateRequest request) {
        MenuItem existing = requireItem(itemId);
        if (request == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "请求参数不能为空");
        }
        Long oldCategoryId = existing.getCategoryId();
        Long newCategoryId = oldCategoryId;
        if (request.categoryId() != null) {
            validateCategoryBelongsToMenu(request.categoryId(), existing.getMenuId());
            newCategoryId = request.categoryId();
        } else if (request.categoryName() != null) {
            newCategoryId = resolveCategoryForItem(existing.getMenuId(), null, request.categoryName());
        }
        boolean categoryChanged = !java.util.Objects.equals(oldCategoryId, newCategoryId);
        Integer oldSort = existing.getSortOrder();
        Integer targetSort = request.sortOrder();
        if (targetSort != null) {
            targetSort = Math.max(1, targetSort);
        }
        if (categoryChanged) {
            if (oldSort != null) {
                shiftItemSort(existing.getMenuId(), oldCategoryId, true, oldSort, null, null, -1, itemId);
            }
            if (targetSort == null) {
                targetSort = nextSortOrder(existing.getMenuId(), newCategoryId);
            }
            shiftItemSort(existing.getMenuId(), newCategoryId, false, targetSort, null, null, 1, itemId);
        } else if (targetSort != null && (oldSort == null || !targetSort.equals(oldSort))) {
            if (oldSort != null && targetSort > oldSort) {
                shiftItemSort(existing.getMenuId(), oldCategoryId, true, oldSort,
                        true, targetSort, -1, itemId);
            } else {
                if (oldSort == null) {
                    shiftItemSort(existing.getMenuId(), oldCategoryId, false, targetSort,
                            null, null, 1, itemId);
                } else {
                    shiftItemSort(existing.getMenuId(), oldCategoryId, false, targetSort,
                            false, oldSort, 1, itemId);
                }
            }
        }

        LambdaUpdateWrapper<MenuItem> update = new LambdaUpdateWrapper<MenuItem>()
                .eq(MenuItem::getId, itemId);
        boolean changed = false;
        if (categoryChanged || (targetSort != null && (oldSort == null || !targetSort.equals(oldSort)))) {
            update.set(MenuItem::getCategoryId, newCategoryId);
            update.set(MenuItem::getSortOrder, targetSort);
            changed = true;
        }
        if (request.name() != null) {
            String name = requireName(request.name(), "菜品名称不能为空");
            if (name.length() > 128) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "菜品名称不能超过128个字符");
            }
            update.set(MenuItem::getName, name);
            changed = true;
        }
        if (request.description() != null) {
            update.set(MenuItem::getDescription, trimToNull(request.description()));
            changed = true;
        }
        if (request.price() != null) {
            update.set(MenuItem::getPrice, normalizePrice(request.price()));
            changed = true;
        }
        if (request.unit() != null) {
            update.set(MenuItem::getUnit, normalizeUnit(request.unit()));
            changed = true;
        }
        if (request.imageUrl() != null) {
            update.set(MenuItem::getImageUrl, trimToNull(request.imageUrl()));
            changed = true;
        }
        if (request.tags() != null) {
            update.set(MenuItem::getTags, trimToNull(request.tags()));
            changed = true;
        }
        if (request.status() != null) {
            update.set(MenuItem::getStatus, normalizeItemStatus(request.status(), ITEM_STATUS_ON));
            changed = true;
        }
        if (request.mealPeriods() != null) {
            update.set(MenuItem::getMealPeriods, trimToNull(request.mealPeriods()));
            changed = true;
        }
        if (changed) {
            update.set(MenuItem::getUpdatedAt, LocalDateTime.now());
            itemMapper.update(null, update);
        }
        return getItem(itemId);
    }

    @Override
    @Transactional
    public void deleteItem(Long itemId) {
        requireItem(itemId);
        itemMapper.deleteById(itemId);
    }

    private LambdaQueryWrapper<MenuItem> buildItemQuery(Long menuId, Long categoryId, String keyword) {
        LambdaQueryWrapper<MenuItem> wrapper = new LambdaQueryWrapper<MenuItem>()
                .eq(MenuItem::getMenuId, menuId);
        if (categoryId != null) {
            wrapper.eq(MenuItem::getCategoryId, categoryId);
        }
        if (StringUtils.hasText(keyword)) {
            String value = keyword.trim();
            wrapper.and(w -> w.like(MenuItem::getName, value)
                    .or().like(MenuItem::getTags, value)
                    .or().like(MenuItem::getDescription, value));
        }
        wrapper.orderByAsc(MenuItem::getSortOrder).orderByAsc(MenuItem::getId);
        return wrapper;
    }

    private Menu requireMenu(Long menuId) {
        Menu menu = menuId == null ? null : menuMapper.selectById(menuId);
        if (menu == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "菜单不存在");
        }
        return menu;
    }

    private MenuCategory requireCategory(Long categoryId) {
        MenuCategory category = categoryId == null ? null : categoryMapper.selectById(categoryId);
        if (category == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "菜单分类不存在");
        }
        return category;
    }

    private MenuItem requireItem(Long itemId) {
        MenuItem item = itemId == null ? null : itemMapper.selectById(itemId);
        if (item == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "菜品不存在");
        }
        return item;
    }

    private void validateCategoryBelongsToMenu(Long categoryId, Long menuId) {
        if (categoryId == null) {
            return;
        }
        MenuCategory category = requireCategory(categoryId);
        if (!menuId.equals(category.getMenuId())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "分类不属于当前菜单");
        }
    }

    private int resolveCreateSortOrder(Long menuId, Long categoryId, Integer requestedSort) {
        if (requestedSort == null) {
            return nextSortOrder(menuId, categoryId);
        }
        return Math.max(1, requestedSort);
    }

    private int nextSortOrder(Long menuId, Long categoryId) {
        LambdaQueryWrapper<MenuItem> wrapper = new LambdaQueryWrapper<MenuItem>()
                .eq(MenuItem::getMenuId, menuId)
                .orderByDesc(MenuItem::getSortOrder)
                .last("LIMIT 1");
        if (categoryId == null) {
            wrapper.isNull(MenuItem::getCategoryId);
        } else {
            wrapper.eq(MenuItem::getCategoryId, categoryId);
        }
        MenuItem last = itemMapper.selectOne(wrapper);
        int max = last == null || last.getSortOrder() == null ? 0 : last.getSortOrder();
        return Math.max(1, max + 1);
    }

    private void shiftItemSort(Long menuId, Long categoryId,
                               boolean greaterThanLower, int lower,
                               Boolean upperInclusive, Integer upper,
                               int delta, Long excludeItemId) {
        LambdaUpdateWrapper<MenuItem> update = new LambdaUpdateWrapper<MenuItem>()
                .eq(MenuItem::getMenuId, menuId)
                .setSql("sort_order = sort_order + (" + delta + ")");
        if (categoryId == null) {
            update.isNull(MenuItem::getCategoryId);
        } else {
            update.eq(MenuItem::getCategoryId, categoryId);
        }
        if (greaterThanLower) {
            update.gt(MenuItem::getSortOrder, lower);
        } else {
            update.ge(MenuItem::getSortOrder, lower);
        }
        if (upper != null) {
            if (Boolean.TRUE.equals(upperInclusive)) {
                update.le(MenuItem::getSortOrder, upper);
            } else {
                update.lt(MenuItem::getSortOrder, upper);
            }
        }
        if (excludeItemId != null) {
            update.ne(MenuItem::getId, excludeItemId);
        }
        itemMapper.update(null, update);
    }

    private Long resolveCategoryForItem(Long menuId, Long categoryId, String categoryName) {
        if (categoryId != null) {
            validateCategoryBelongsToMenu(categoryId, menuId);
            return categoryId;
        }
        if (categoryName == null) {
            return null;
        }
        if (!StringUtils.hasText(categoryName)) {
            return null;
        }
        String name = categoryName.trim();
        if (name.length() > 64) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "分类名称不能超过64个字符");
        }
        MenuCategory existing = categoryMapper.selectOne(new LambdaQueryWrapper<MenuCategory>()
                .eq(MenuCategory::getMenuId, menuId)
                .eq(MenuCategory::getName, name)
                .orderByAsc(MenuCategory::getId)
                .last("LIMIT 1"));
        if (existing != null) {
            return existing.getId();
        }
        Integer maxSort = 0;
        List<MenuCategory> categories = categoryMapper.selectList(
                new LambdaQueryWrapper<MenuCategory>().eq(MenuCategory::getMenuId, menuId));
        for (MenuCategory category : categories) {
            if (category.getSortOrder() != null && category.getSortOrder() > maxSort) {
                maxSort = category.getSortOrder();
            }
        }
        MenuCategory created = new MenuCategory();
        created.setMenuId(menuId);
        created.setName(name);
        created.setStatus(STATUS_ENABLED);
        created.setSortOrder(maxSort + 1);
        categoryMapper.insert(created);
        return created.getId();
    }

    private Map<Long, String> categoryNameMap(Long menuId) {
        List<MenuCategory> categories = categoryMapper.selectList(
                new LambdaQueryWrapper<MenuCategory>()
                        .eq(MenuCategory::getMenuId, menuId)
                        .orderByAsc(MenuCategory::getSortOrder)
                        .orderByAsc(MenuCategory::getId));
        Map<Long, String> names = new HashMap<>();
        for (MenuCategory category : categories) {
            names.put(category.getId(), category.getName());
        }
        return names;
    }

    private MenuView toMenuView(Menu menu) {
        Long categoryCount = categoryMapper.selectCount(
                new LambdaQueryWrapper<MenuCategory>().eq(MenuCategory::getMenuId, menu.getId()));
        Long itemCount = itemMapper.selectCount(
                new LambdaQueryWrapper<MenuItem>().eq(MenuItem::getMenuId, menu.getId()));
        return new MenuView(
                menu.getId(),
                menu.getHotelId(),
                menu.getName(),
                menu.getDescription(),
                menu.getWeekday(),
                menu.getMenuType(),
                menu.getStatus(),
                menu.getSortOrder(),
                categoryCount == null ? 0L : categoryCount,
                itemCount == null ? 0L : itemCount,
                menu.getCreatedAt(),
                menu.getUpdatedAt());
    }

    private MenuCategoryView toCategoryView(MenuCategory category) {
        Long itemCount = itemMapper.selectCount(
                new LambdaQueryWrapper<MenuItem>().eq(MenuItem::getCategoryId, category.getId()));
        return new MenuCategoryView(
                category.getId(),
                category.getMenuId(),
                category.getName(),
                category.getStatus(),
                category.getSortOrder(),
                itemCount == null ? 0L : itemCount,
                category.getCreatedAt(),
                category.getUpdatedAt());
    }

    private MenuItemView toItemView(MenuItem item, String categoryName, Long hotelId) {
        return new MenuItemView(
                item.getId(),
                item.getMenuId(),
                item.getCategoryId(),
                categoryName,
                item.getName(),
                item.getDescription(),
                item.getPrice(),
                item.getUnit(),
                item.getImageUrl(),
                item.getTags(),
                item.getStatus(),
                item.getSortOrder(),
                item.getMealPeriods(),
                item.getCreatedAt(),
                item.getUpdatedAt());
    }

    private String requireName(String value, String message) {
        if (!StringUtils.hasText(value)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, message);
        }
        return value.trim();
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private String normalizeMenuType(String value) {
        if (!StringUtils.hasText(value)) {
            return DEFAULT_MENU_TYPE;
        }
        String type = value.trim().toUpperCase(Locale.ROOT);
        return type.length() > 32 ? type.substring(0, 32) : type;
    }

    private String normalizeUnit(String value) {
        return StringUtils.hasText(value) ? value.trim() : DEFAULT_UNIT;
    }

    private BigDecimal normalizePrice(BigDecimal price) {
        if (price == null) {
            return BigDecimal.ZERO;
        }
        if (price.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "价格不能小于0");
        }
        return price;
    }

    private int normalizeBinaryStatus(Integer status, int defaultStatus) {
        if (status == null) {
            return defaultStatus;
        }
        if (status != STATUS_ENABLED && status != STATUS_DISABLED) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "状态不合法");
        }
        return status;
    }

    private int normalizeItemStatus(Integer status, int defaultStatus) {
        if (status == null) {
            return defaultStatus;
        }
        if (status != ITEM_STATUS_ON && status != ITEM_STATUS_OFF && status != ITEM_STATUS_SOLD_OUT) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "菜品状态不合法");
        }
        return status;
    }
}
