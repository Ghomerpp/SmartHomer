package com.smarthome.ai.controller.menu;

import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.dto.resp.menu.MenuDetailView;
import com.smarthome.ai.dto.resp.menu.MenuItemView;
import com.smarthome.ai.dto.resp.menu.MenuView;
import com.smarthome.ai.service.menu.MenuService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class MenuController {

    private final MenuService menuService;

    public MenuController(MenuService menuService) {
        this.menuService = menuService;
    }

    @GetMapping("/menus")
    public Result<List<MenuView>> list(@RequestParam("hotelId") Long hotelId) {
        return Result.success(menuService.listPublicMenus(hotelId));
    }

    @GetMapping("/menus/{menuId}")
    public Result<MenuDetailView> detail(@PathVariable("menuId") Long menuId) {
        return Result.success(menuService.getPublicMenu(menuId));
    }

    @GetMapping("/menu-items")
    public Result<List<MenuItemView>> items(@RequestParam("menuId") Long menuId,
                                            @RequestParam(value = "categoryId", required = false) Long categoryId,
                                            @RequestParam(value = "keyword", required = false) String keyword) {
        return Result.success(menuService.listPublicItems(menuId, categoryId, keyword));
    }
}
