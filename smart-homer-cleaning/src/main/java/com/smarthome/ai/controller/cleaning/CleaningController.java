package com.smarthome.ai.controller.cleaning;

import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.dto.req.cleaning.UpdateCleaningRequest;
import com.smarthome.ai.dto.resp.cleaning.CleaningRequestView;
import com.smarthome.ai.service.cleaning.CleaningService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/api/v1/cleaning-requests")
public class CleaningController {

    private final CleaningService cleaningService;

    public CleaningController(CleaningService cleaningService) {
        this.cleaningService = cleaningService;
    }

    @GetMapping
    public Result<List<CleaningRequestView>> pending() {
        return Result.success(cleaningService.listPending());
    }

    @PatchMapping("/{id}")
    public Result<CleaningRequestView> update(@PathVariable("id") Long id,
                                              @Valid @RequestBody UpdateCleaningRequest request) {
        if (!"DONE".equals(request.status().trim().toUpperCase(Locale.ROOT))) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "清洁任务仅支持更新状态为 DONE");
        }
        return Result.success(cleaningService.complete(id));
    }
}
