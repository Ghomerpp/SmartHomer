package com.smarthome.ai.dto.req.knowledge;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record KnowledgeBaseUpdateRequest(
        @Size(max = 64, message = "知识库名称不能超过64个字符")
        String name,

        @Size(max = 512, message = "知识库说明不能超过512个字符")
        String description,

        @Min(value = 0, message = "状态不合法")
        @Max(value = 1, message = "状态不合法")
        Integer status) {
}
