package com.smarthome.ai.controller;

import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.config.LlmConfigService;
import com.smarthome.ai.dto.req.LlmSwitchRequest;
import com.smarthome.ai.dto.resp.LlmConfigView;
import com.smarthome.ai.service.LlmModelCatalog;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 运行时大模型切换接口（本地管理用途）
 */
@RestController
@RequestMapping("/api/llm")
public class LlmConfigController {

    private final LlmConfigService configService;
    private final LlmModelCatalog modelCatalog;

    public LlmConfigController(LlmConfigService configService,
                               LlmModelCatalog modelCatalog) {
        this.configService = configService;
        this.modelCatalog = modelCatalog;
    }

    @GetMapping("/config")
    public Result<LlmConfigView> getConfig() {
        return Result.success(configService.describe());
    }

    @PostMapping("/config")
    public Result<LlmConfigView> switchConfig(@Valid @RequestBody LlmSwitchRequest request) {
        return Result.success(configService.switchTo(request.provider(), request.model()));
    }

    @GetMapping("/models")
    public Result<List<String>> listModels(@RequestParam("provider") String provider) {
        return Result.success(modelCatalog.list(provider));
    }
}
