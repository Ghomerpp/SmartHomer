package com.smarthome.ai.service.impl.menu;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.common.security.StaffPrincipal;
import com.smarthome.ai.dto.resp.menu.MenuImageBatchResult;
import com.smarthome.ai.dto.resp.menu.MenuImageGenerationJobView;
import com.smarthome.ai.entity.menu.Menu;
import com.smarthome.ai.entity.menu.MenuImageGenerationJob;
import com.smarthome.ai.entity.menu.MenuItem;
import com.smarthome.ai.mapper.menu.MenuImageGenerationJobMapper;
import com.smarthome.ai.mapper.menu.MenuItemMapper;
import com.smarthome.ai.mapper.menu.MenuMapper;
import com.smarthome.ai.service.menu.MenuImageGenerationService;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class MenuImageGenerationServiceImpl implements MenuImageGenerationService {

    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_RUNNING = "RUNNING";
    private static final String PROVIDER_DIFY = "DIFY";

    private final MenuMapper menuMapper;
    private final MenuItemMapper itemMapper;
    private final MenuImageGenerationJobMapper jobMapper;
    private final MenuImageGenerationWorker worker;

    public MenuImageGenerationServiceImpl(MenuMapper menuMapper,
                                          MenuItemMapper itemMapper,
                                          MenuImageGenerationJobMapper jobMapper,
                                          MenuImageGenerationWorker worker) {
        this.menuMapper = menuMapper;
        this.itemMapper = itemMapper;
        this.jobMapper = jobMapper;
        this.worker = worker;
    }

    @Override
    public MenuImageGenerationJobView createItemJob(Long itemId, StaffPrincipal staff) {
        MenuItem item = requireItem(itemId);
        Menu menu = requireMenu(item.getMenuId());
        MenuImageGenerationJob job = submitJob(item, menu, staff);
        return toView(job, item);
    }

    @Override
    public MenuImageBatchResult createMenuJobs(Long menuId, boolean onlyMissing, StaffPrincipal staff) {
        Menu menu = requireMenu(menuId);
        List<MenuItem> items = itemMapper.selectList(new LambdaQueryWrapper<MenuItem>()
                .eq(MenuItem::getMenuId, menuId)
                .orderByAsc(MenuItem::getSortOrder)
                .orderByAsc(MenuItem::getId));
        if (items.isEmpty()) {
            return new MenuImageBatchResult(0, 0, List.of());
        }
        Set<Long> activeItemIds = activeItemIds(items.stream().map(MenuItem::getId).toList());
        List<MenuImageGenerationJobView> jobs = new ArrayList<>();
        int created = 0;
        int skipped = 0;
        for (MenuItem item : items) {
            if ((onlyMissing && StringUtils.hasText(item.getImageUrl()))
                    || activeItemIds.contains(item.getId())) {
                skipped++;
                continue;
            }
            MenuImageGenerationJob job = submitJob(item, menu, staff);
            jobs.add(toView(job, item));
            created++;
        }
        return new MenuImageBatchResult(created, skipped, jobs);
    }

    @Override
    public List<MenuImageGenerationJobView> listMenuJobs(Long menuId, int limit) {
        requireMenu(menuId);
        List<MenuItem> items = itemMapper.selectList(new LambdaQueryWrapper<MenuItem>()
                .eq(MenuItem::getMenuId, menuId));
        if (items.isEmpty()) {
            return List.of();
        }
        Map<Long, MenuItem> itemMap = new HashMap<>();
        for (MenuItem item : items) {
            itemMap.put(item.getId(), item);
        }
        int safeLimit = Math.min(Math.max(limit, 1), 500);
        List<MenuImageGenerationJob> jobs = jobMapper.selectList(
                new LambdaQueryWrapper<MenuImageGenerationJob>()
                        .in(MenuImageGenerationJob::getMenuItemId, itemMap.keySet())
                        .orderByDesc(MenuImageGenerationJob::getId)
                        .last("LIMIT " + safeLimit));
        return jobs.stream().map(job -> toView(job, itemMap.get(job.getMenuItemId()))).toList();
    }

    @Override
    public List<MenuImageGenerationJobView> listItemJobs(Long itemId) {
        MenuItem item = requireItem(itemId);
        List<MenuImageGenerationJob> jobs = jobMapper.selectList(
                new LambdaQueryWrapper<MenuImageGenerationJob>()
                        .eq(MenuImageGenerationJob::getMenuItemId, itemId)
                        .orderByDesc(MenuImageGenerationJob::getId)
                        .last("LIMIT 20"));
        return jobs.stream().map(job -> toView(job, item)).toList();
    }

    private MenuImageGenerationJob submitJob(MenuItem item, Menu menu, StaffPrincipal staff) {
        MenuImageGenerationJob job = new MenuImageGenerationJob();
        job.setHotelId(menu.getHotelId());
        job.setMenuItemId(item.getId());
        job.setStatus(STATUS_PENDING);
        job.setProvider(PROVIDER_DIFY);
        job.setRequestedBy(staff == null ? null : staff.staffId());
        jobMapper.insert(job);
        worker.process(job.getId());
        return jobMapper.selectById(job.getId());
    }

    private Set<Long> activeItemIds(List<Long> itemIds) {
        if (itemIds == null || itemIds.isEmpty()) {
            return Set.of();
        }
        List<MenuImageGenerationJob> active = jobMapper.selectList(
                new LambdaQueryWrapper<MenuImageGenerationJob>()
                        .in(MenuImageGenerationJob::getMenuItemId, itemIds)
                        .in(MenuImageGenerationJob::getStatus, STATUS_PENDING, STATUS_RUNNING));
        Set<Long> ids = new HashSet<>();
        for (MenuImageGenerationJob job : active) {
            ids.add(job.getMenuItemId());
        }
        return ids;
    }

    private Menu requireMenu(Long menuId) {
        Menu menu = menuId == null ? null : menuMapper.selectById(menuId);
        if (menu == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "菜单不存在");
        }
        return menu;
    }

    private MenuItem requireItem(Long itemId) {
        MenuItem item = itemId == null ? null : itemMapper.selectById(itemId);
        if (item == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "菜品不存在");
        }
        return item;
    }

    private MenuImageGenerationJobView toView(MenuImageGenerationJob job, MenuItem item) {
        return new MenuImageGenerationJobView(
                job.getId(),
                item == null ? null : item.getMenuId(),
                job.getMenuItemId(),
                item == null ? null : item.getName(),
                job.getStatus(),
                job.getProvider(),
                job.getPrompt(),
                job.getImageUrl(),
                job.getErrorMessage(),
                job.getCreatedAt(),
                job.getStartedAt(),
                job.getFinishedAt());
    }
}
