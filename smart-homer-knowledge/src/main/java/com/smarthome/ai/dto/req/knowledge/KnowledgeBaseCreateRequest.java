package com.smarthome.ai.dto.req.knowledge;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record KnowledgeBaseCreateRequest(
        @NotBlank(message = "知识库名称不能为空")
        @Size(max = 64, message = "知识库名称不能超过64个字符")
        String name,

        @Size(max = 512, message = "知识库说明不能超过512个字符")
        String description) {
}
