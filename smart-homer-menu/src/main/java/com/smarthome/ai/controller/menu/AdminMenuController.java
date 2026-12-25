package com.smarthome.ai.controller.menu;

import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.common.security.StaffContext;
import com.smarthome.ai.common.security.StaffPrincipal;
import com.smarthome.ai.dto.req.menu.CreateMenuImageJobsRequest;
import com.smarthome.ai.dto.req.menu.MenuCategoryCreateRequest;
import com.smarthome.ai.dto.req.menu.MenuCategoryUpdateRequest;
import com.smarthome.ai.dto.req.menu.MenuCreateRequest;
import com.smarthome.ai.dto.req.menu.MenuItemCreateRequest;
import com.smarthome.ai.dto.req.menu.MenuItemUpdateRequest;
import com.smarthome.ai.dto.req.menu.MenuUpdateRequest;
import com.smarthome.ai.dto.resp.menu.MenuCategoryView;
import com.smarthome.ai.dto.resp.menu.MenuImageBatchResult;
import com.smarthome.ai.dto.resp.menu.MenuImageGenerationJobView;
import com.smarthome.ai.dto.resp.menu.MenuImageUploadView;
import com.smarthome.ai.dto.resp.menu.MenuItemView;
import com.smarthome.ai.dto.resp.menu.MenuView;
import com.smarthome.ai.service.menu.MenuImageGenerationService;
import com.smarthome.ai.service.menu.MenuImageStorageService;
import com.smarthome.ai.service.menu.MenuService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminMenuController {

    private final MenuService menuService;
    private final MenuImageStorageService imageStorageService;
    private final MenuImageGenerationService imageGenerationService;

    public AdminMenuController(MenuService menuService,
                               MenuImageStorageService imageStorageService,
                               MenuImageGenerationService imageGenerationService) {
        this.menuService = menuService;
        this.imageStorageService = imageStorageService;
        this.imageGenerationService = imageGenerationService;
    }

    @GetMapping("/menus")
    public Result<List<MenuView>> listMenus(@RequestParam(value = "hotelId", required = false) Long hotelId) {
        Long resolvedHotelId = resolveHotelId(hotelId);
        return Result.success(menuService.listMenus(resolvedHotelId));
    }

    @PostMapping("/menus")
    public Result<MenuView> createMenu(@Valid @RequestBody MenuCreateRequest request) {
        StaffContext.requireHotelAccess(request.hotelId());
        return Result.success(menuService.createMenu(request));
    }

    @PatchMapping("/menus/{id}")
    public Result<MenuView> updateMenu(@PathVariable("id") Long id,
                                       @Valid @RequestBody MenuUpdateRequest request) {
        requireMenuAccess(id);
        return Result.success(menuService.updateMenu(id, request));
    }

    @DeleteMapping("/menus/{id}")
    public Result<Void> deleteMenu(@PathVariable("id") Long id) {
        requireMenuAccess(id);
        menuService.deleteMenu(id);
        return Result.success();
    }

    @GetMapping("/menu-categories")
    public Result<List<MenuCategoryView>> listCategories(@RequestParam("menuId") Long menuId) {
        requireMenuAccess(menuId);
        return Result.success(menuService.listCategories(menuId));
    }

    @PostMapping("/menu-categories")
    public Result<MenuCategoryView> createCategory(@Valid @RequestBody MenuCategoryCreateRequest request) {
        requireMenuAccess(request.menuId());
        return Result.success(menuService.createCategory(request));
    }

    @PatchMapping("/menu-categories/{id}")
    public Result<MenuCategoryView> updateCategory(@PathVariable("id") Long id,
                                                   @Valid @RequestBody MenuCategoryUpdateRequest request) {
        requireCategoryAccess(id);
        return Result.success(menuService.updateCategory(id, request));
    }

    @DeleteMapping("/menu-categories/{id}")
    public Result<Void> deleteCategory(@PathVariable("id") Long id) {
        requireCategoryAccess(id);
        menuService.deleteCategory(id);
        return Result.success();
    }

    @GetMapping("/menu-items")
    public Result<List<MenuItemView>> listItems(@RequestParam("menuId") Long menuId,
                                                @RequestParam(value = "categoryId", required = false) Long categoryId,
                                                @RequestParam(value = "keyword", required = false) String keyword) {
        requireMenuAccess(menuId);
        return Result.success(menuService.listItems(menuId, categoryId, keyword));
    }

    @GetMapping("/menu-items/{id}")
    public Result<MenuItemView> getItem(@PathVariable("id") Long id) {
        requireItemAccess(id);
        return Result.success(menuService.getItem(id));
    }

    @PostMapping("/menu-items")
    public Result<MenuItemView> createItem(@Valid @RequestBody MenuItemCreateRequest request) {
        requireMenuAccess(request.menuId());
        return Result.success(menuService.createItem(request));
    }

    @PatchMapping("/menu-items/{id}")
    public Result<MenuItemView> updateItem(@PathVariable("id") Long id,
                                           @Valid @RequestBody MenuItemUpdateRequest request) {
        requireItemAccess(id);
        return Result.success(menuService.updateItem(id, request));
    }

    @DeleteMapping("/menu-items/{id}")
    public Result<Void> deleteItem(@PathVariable("id") Long id) {
        requireItemAccess(id);
        menuService.deleteItem(id);
        return Result.success();
    }

    @PostMapping(value = "/menu-item-images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<MenuImageUploadView> uploadImage(@RequestPart("file") MultipartFile file,
                                                   @RequestParam(value = "hotelId", required = false) Long hotelId) {
        Long resolvedHotelId = resolveHotelId(hotelId);
        MenuImageStorageService.StoredImage stored = imageStorageService.save(file, resolvedHotelId);
        return Result.success(new MenuImageUploadView(stored.url(), stored.fileName(), stored.size()));
    }

    @PostMapping("/menu-items/{id}/image-generation-jobs")
    public Result<MenuImageGenerationJobView> createItemImageJob(@PathVariable("id") Long id) {
        requireItemAccess(id);
        StaffPrincipal staff = StaffContext.requireStaff();
        return Result.success(imageGenerationService.createItemJob(id, staff));
    }

    @PostMapping("/menus/{menuId}/image-generation-jobs")
    public Result<MenuImageBatchResult> createMenuImageJobs(
            @PathVariable("menuId") Long menuId,
            @RequestBody(required = false) CreateMenuImageJobsRequest request) {
        requireMenuAccess(menuId);
        StaffPrincipal staff = StaffContext.requireStaff();
        boolean onlyMissing = request == null || !Boolean.FALSE.equals(request.onlyMissing());
        return Result.success(imageGenerationService.createMenuJobs(menuId, onlyMissing, staff));
    }

    @GetMapping("/menus/{menuId}/image-generation-jobs")
    public Result<List<MenuImageGenerationJobView>> listMenuImageJobs(
            @PathVariable("menuId") Long menuId,
            @RequestParam(value = "limit", required = false, defaultValue = "50") Integer limit) {
        requireMenuAccess(menuId);
        return Result.success(imageGenerationService.listMenuJobs(menuId, limit == null ? 50 : limit));
    }

    @GetMapping("/menu-items/{id}/image-generation-jobs")
    public Result<List<MenuImageGenerationJobView>> listItemImageJobs(@PathVariable("id") Long id) {
        requireItemAccess(id);
        return Result.success(imageGenerationService.listItemJobs(id));
    }

    private Long resolveHotelId(Long requested) {
        StaffPrincipal staff = StaffContext.requireStaff();
        Long hotelId = requested != null ? requested : staff.hotelId();
        if (hotelId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "hotelId 不能为空");
        }
        StaffContext.requireHotelAccess(hotelId);
        return hotelId;
    }

    private void requireMenuAccess(Long menuId) {
        MenuView menu = menuService.getMenu(menuId);
        StaffContext.requireHotelAccess(menu.hotelId());
    }

    private void requireCategoryAccess(Long categoryId) {
        MenuCategoryView category = menuService.getCategory(categoryId);
        requireMenuAccess(category.menuId());
    }

    private void requireItemAccess(Long itemId) {
        MenuItemView item = menuService.getItem(itemId);
        requireMenuAccess(item.menuId());
    }
}
