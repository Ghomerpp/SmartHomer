package com.smarthome.ai.tool;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.dto.llm.LlmTool;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ToolRegistryTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldExposeToolDefinitions() {
        ToolRegistry registry = new ToolRegistry(
                List.of(new StubTool("control_light", "{\"type\":\"object\"}")), objectMapper);

        List<LlmTool> definitions = registry.getToolDefinitions();

        assertThat(definitions).hasSize(1);
        assertThat(definitions.get(0).type()).isEqualTo("function");
        assertThat(definitions.get(0).function().name()).isEqualTo("control_light");
        assertThat(definitions.get(0).function().parameters().get("type").asText()).isEqualTo("object");
    }

    @Test
    void shouldDispatchArgumentsToTool() {
        StubTool tool = new StubTool("control_light", "{\"type\":\"object\"}");
        ToolRegistry registry = new ToolRegistry(List.of(tool), objectMapper);

        ToolResult result = registry.execute("control_light", "{\"brightness\":70}");

        assertThat(result.success()).isTrue();
        assertThat(tool.lastArgs).containsEntry("brightness", 70);
    }

    @Test
    void shouldReturnFailureForUnknownTool() {
        ToolRegistry registry = new ToolRegistry(List.of(), objectMapper);

        ToolResult result = registry.execute("unknown", "{}");

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("不支持的工具");
    }

    @Test
    void shouldReturnFailureForMalformedArguments() {
        StubTool tool = new StubTool("control_light", "{\"type\":\"object\"}");
        ToolRegistry registry = new ToolRegistry(List.of(tool), objectMapper);

        ToolResult result = registry.execute("control_light", "not-json");

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("参数格式错误");
        assertThat(tool.lastArgs).isNull();
    }

    @Test
    void shouldRejectDuplicateToolNames() {
        StubTool first = new StubTool("control_light", "{\"type\":\"object\"}");
        StubTool second = new StubTool("control_light", "{\"type\":\"object\"}");

        assertThatThrownBy(() -> new ToolRegistry(List.of(first, second), objectMapper))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("工具名重复");
    }

    @Test
    void shouldRejectInvalidSchema() {
        StubTool tool = new StubTool("control_light", "not-json");

        assertThatThrownBy(() -> new ToolRegistry(List.of(tool), objectMapper))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("schema");
    }

    static class StubTool implements BaseTool {

        private final String name;
        private final String schema;
        private Map<String, Object> lastArgs;

        StubTool(String name, String schema) {
            this.name = name;
            this.schema = schema;
        }

        @Override
        public String getToolName() {
            return name;
        }

        @Override
        public String getToolDescription() {
            return "测试工具";
        }

        @Override
        public String getParametersSchema() {
            return schema;
        }

        @Override
        public ToolResult execute(Map<String, Object> args) {
            lastArgs = args;
            return ToolResult.success("ok");
        }
    }
}
