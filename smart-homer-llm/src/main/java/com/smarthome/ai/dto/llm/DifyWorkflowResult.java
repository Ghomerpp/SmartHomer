package com.smarthome.ai.dto.llm;

import java.util.Map;

public record DifyWorkflowResult(
        String workflowRunId,
        String status,
        Map<String, Object> outputs,
        String error,
        Double elapsedTime) {

    public boolean succeeded() {
        return "succeeded".equalsIgnoreCase(status);
    }

    public String outputString(String key) {
        if (outputs == null || !outputs.containsKey(key) || outputs.get(key) == null) {
            return null;
        }
        return String.valueOf(outputs.get(key));
    }
}
