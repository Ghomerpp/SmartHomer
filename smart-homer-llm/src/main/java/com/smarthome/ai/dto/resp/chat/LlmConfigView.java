package com.smarthome.ai.dto.resp.chat;

import java.util.List;

public record LlmConfigView(
        String activeProvider,
        String model,
        String effectiveProvider,
        String effectiveModel,
        List<LlmProviderView> providers) {
}
