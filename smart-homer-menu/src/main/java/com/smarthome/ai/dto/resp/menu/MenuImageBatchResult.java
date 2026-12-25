package com.smarthome.ai.dto.resp.menu;

import java.util.List;

public record MenuImageBatchResult(
        int created,
        int skipped,
        List<MenuImageGenerationJobView> jobs) {
}
