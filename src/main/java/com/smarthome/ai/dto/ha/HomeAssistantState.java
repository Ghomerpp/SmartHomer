package com.smarthome.ai.dto.ha;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * Home Assistant 实体状态
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record HomeAssistantState(
        @JsonProperty("entity_id") String entityId,
        String state,
        JsonNode attributes) {

    public String friendlyName() {
        if (attributes != null) {
            JsonNode name = attributes.get("friendly_name");
            if (name != null && !name.asText().isBlank()) {
                return name.asText();
            }
        }
        return entityId;
    }
}
