package com.smarthome.ai.controller;

import com.smarthome.ai.common.result.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 骨架自检接口，用于验证统一返回格式与链路
 */
@RestController
@RequestMapping("/api/system")
public class SystemController {

    @GetMapping("/ping")
    public Result<String> ping() {
        return Result.success("pong");
    }
}
