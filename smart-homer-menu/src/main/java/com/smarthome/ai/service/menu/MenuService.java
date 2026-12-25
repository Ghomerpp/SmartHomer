package com.smarthome.ai.service.menu;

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

import java.util.List;

public interface MenuService {

    List<MenuView> listPublicMenus(Long hotelId);

    MenuDetailView getPublicMenu(Long menuId);

    List<MenuItemView> listPublicItems(Long menuId, Long categoryId, String keyword);

    List<MenuView> listMenus(Long hotelId);

    MenuView getMenu(Long menuId);

    MenuView createMenu(MenuCreateRequest request);

    MenuView updateMenu(Long menuId, MenuUpdateRequest request);

    void deleteMenu(Long menuId);

    List<MenuCategoryView> listCategories(Long menuId);

    MenuCategoryView getCategory(Long categoryId);

    MenuCategoryView createCategory(MenuCategoryCreateRequest request);

    MenuCategoryView updateCategory(Long categoryId, MenuCategoryUpdateRequest request);

    void deleteCategory(Long categoryId);

    List<MenuItemView> listItems(Long menuId, Long categoryId, String keyword);

    MenuItemView getItem(Long itemId);

    MenuItemView createItem(MenuItemCreateRequest request);

    MenuItemView updateItem(Long itemId, MenuItemUpdateRequest request);

    void deleteItem(Long itemId);
}
