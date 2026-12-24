package com.smarthome.ai.controller.system;

import com.smarthome.ai.common.result.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 骨架自检接口，用于验证统一返回格式与链路
 */
@RestController
@RequestMapping("/api/v1/system")
public class SystemController {

    @GetMapping("/status")
    public Result<String> status() {
        return Result.success("pong");
    }
}
