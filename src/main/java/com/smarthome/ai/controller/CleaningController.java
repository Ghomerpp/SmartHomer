package com.smarthome.ai.controller;

import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.dto.resp.CleaningRequestView;
import com.smarthome.ai.service.CleaningService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/cleaning")
public class CleaningController {

    private final CleaningService cleaningService;

    public CleaningController(CleaningService cleaningService) {
        this.cleaningService = cleaningService;
    }

    @GetMapping("/requests")
    public Result<List<CleaningRequestView>> pending() {
        return Result.success(cleaningService.listPending());
    }

    @PostMapping("/requests/{id}/complete")
    public Result<CleaningRequestView> complete(@PathVariable("id") Long id) {
        return Result.success(cleaningService.complete(id));
    }
}
