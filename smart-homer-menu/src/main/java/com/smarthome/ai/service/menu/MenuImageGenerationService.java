package com.smarthome.ai.service.menu;

import com.smarthome.ai.common.security.StaffPrincipal;
import com.smarthome.ai.dto.resp.menu.MenuImageBatchResult;
import com.smarthome.ai.dto.resp.menu.MenuImageGenerationJobView;

import java.util.List;

public interface MenuImageGenerationService {

    MenuImageGenerationJobView createItemJob(Long itemId, StaffPrincipal staff);

    MenuImageBatchResult createMenuJobs(Long menuId, boolean onlyMissing, StaffPrincipal staff);

    List<MenuImageGenerationJobView> listMenuJobs(Long menuId, int limit);

    List<MenuImageGenerationJobView> listItemJobs(Long itemId);
}
