package com.smarthome.ai.controller.llm;

import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.config.LlmConfigService;
import com.smarthome.ai.dto.req.chat.LlmSwitchRequest;
import com.smarthome.ai.dto.resp.chat.LlmConfigView;
import com.smarthome.ai.service.chat.LlmModelCatalog;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 运行时大模型切换接口（本地管理用途）
 */
@RestController
@RequestMapping("/api/v1")
public class LlmConfigController {

    private final LlmConfigService configService;
    private final LlmModelCatalog modelCatalog;

    public LlmConfigController(LlmConfigService configService,
                               LlmModelCatalog modelCatalog) {
        this.configService = configService;
        this.modelCatalog = modelCatalog;
    }

    @GetMapping("/llm-config")
    public Result<LlmConfigView> getConfig() {
        return Result.success(configService.describe());
    }

    @PutMapping("/llm-config")
    public Result<LlmConfigView> switchConfig(@Valid @RequestBody LlmSwitchRequest request) {
        return Result.success(configService.switchTo(request.provider(), request.model()));
    }

    @GetMapping("/llm-models")
    public Result<List<String>> listModels(@RequestParam("provider") String provider) {
        return Result.success(modelCatalog.list(provider));
    }
}
