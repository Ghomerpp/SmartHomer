package com.smarthome.ai.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.smarthome.ai.client.HomeAssistantClient;
import com.smarthome.ai.common.constant.DeviceConstants;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.common.security.DeviceScopeContext;
import com.smarthome.ai.dto.ha.HomeAssistantState;
import com.smarthome.ai.service.device.DeviceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 灯光控制工具：亮度 0-100、色温 2700-6500K，参数在 Java 层硬校验，统一通过 HA 执行
 */
@Component
public class ControlLightTool implements BaseTool {

    private static final Logger log = LoggerFactory.getLogger(ControlLightTool.class);

    private static final String DOMAIN = "light";
    private static final String PARAMETERS_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "device_name": {
                  "type": "string",
                  "description": "设备名称，例如：客厅主灯、卧室台灯"
                },
                "power": {
                  "type": "string",
                  "enum": ["on", "off"],
                  "description": "开关状态"
                },
                "brightness": {
                  "type": "integer",
                  "minimum": 0,
                  "maximum": 100,
                  "description": "亮度百分比，0-100"
                },
                "color_temp": {
                  "type": "integer",
                  "minimum": 2700,
                  "maximum": 6500,
                  "description": "色温，单位开尔文，2700(暖黄)到6500(冷白)"
                }
              }
            }
            """;

    private final HomeAssistantClient homeAssistantClient;
    private final DeviceService deviceService;

    public ControlLightTool(HomeAssistantClient homeAssistantClient, DeviceService deviceService) {
        this.homeAssistantClient = homeAssistantClient;
        this.deviceService = deviceService;
    }

    @Override
    public String getToolName() {
        return "control_light";
    }

    @Override
    public String getToolDescription() {
        return "控制灯光：开灯、关灯、调节亮度(0-100)、调节色温(2700-6500K)。"
                + "用户提到某盏灯的开关、调亮、调暗、冷暖光时使用。";
    }

    @Override
    public String getParametersSchema() {
        return PARAMETERS_SCHEMA;
    }

    @Override
    public ToolResult execute(Map<String, Object> args) {
        try {
            return doExecute(args);
        } catch (BusinessException e) {
            log.warn("control_light 执行失败: {}", e.getMessage());
            return ToolResult.failure(e.getMessage());
        }
    }

    private ToolResult doExecute(Map<String, Object> args) {
        String deviceName = stringArg(args, "device_name");
        String power = stringArg(args, "power");
        Integer brightness = intArg(args, "brightness");
        Integer colorTemp = intArg(args, "color_temp");

        if (!StringUtils.hasText(deviceName) && DeviceScopeContext.currentRoomId() == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "请先告诉我要控制哪盏灯");
        }
        validatePower(power);
        validateBrightness(brightness);
        validateColorTemp(colorTemp);

        HomeAssistantState device = deviceService.resolveDevice(deviceName, DOMAIN);
        ensureAvailable(device);
        String displayName = device.friendlyName();

        if ("off".equals(power)) {
            Map<String, Object> payload = Map.of("entity_id", device.entityId());
            homeAssistantClient.callService(DOMAIN, "turn_off", payload);
            return ToolResult.success("已关闭" + displayName, buildData(device, "off", null, null));
        }

        if (power == null && brightness == null && colorTemp == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "请说明是要打开、关闭，还是调节亮度/色温");
        }

        if (colorTemp != null && !supportsColorTemp(device)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, displayName + "不支持调节色温");
        }

        Map<String, Object> payload = new HashMap<>();
        payload.put("entity_id", device.entityId());
        if (brightness != null) {
            payload.put("brightness_pct", brightness);
        }
        if (colorTemp != null) {
            payload.put("color_temp_kelvin", colorTemp);
        }
        homeAssistantClient.callService(DOMAIN, "turn_on", payload);

        return ToolResult.success(
                buildMessage(displayName, brightness, colorTemp),
                buildData(device, "on", brightness, colorTemp));
    }

    private void ensureAvailable(HomeAssistantState device) {
        HomeAssistantState current = homeAssistantClient.getState(device.entityId());
        if (current != null && ("unavailable".equalsIgnoreCase(current.state())
                || "unknown".equalsIgnoreCase(current.state()))) {
            throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE,
                    device.friendlyName() + "当前不在线，无法执行操作");
        }
    }

    private void validatePower(String power) {
        if (power != null && !"on".equals(power) && !"off".equals(power)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "power 只能是 on 或 off");
        }
    }

    private void validateBrightness(Integer brightness) {
        if (brightness != null
                && (brightness < DeviceConstants.MIN_BRIGHTNESS || brightness > DeviceConstants.MAX_BRIGHTNESS)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "亮度必须在 0-100 之间");
        }
    }

    private void validateColorTemp(Integer colorTemp) {
        if (colorTemp != null
                && (colorTemp < DeviceConstants.MIN_COLOR_TEMP || colorTemp > DeviceConstants.MAX_COLOR_TEMP)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "色温必须在 2700-6500K 之间");
        }
    }

    private boolean supportsColorTemp(HomeAssistantState device) {
        JsonNode modes = device.attributes() == null ? null : device.attributes().get("supported_color_modes");
        if (modes == null || !modes.isArray()) {
            return true;
        }
        for (JsonNode mode : modes) {
            String value = mode.asText();
            if ("color_temp".equals(value) || "color_temp_kelvin".equals(value)) {
                return true;
            }
        }
        return false;
    }

    private String buildMessage(String displayName, Integer brightness, Integer colorTemp) {
        if (brightness == null && colorTemp == null) {
            return "已打开" + displayName;
        }
        StringBuilder message = new StringBuilder("已把").append(displayName);
        if (brightness != null) {
            message.append("亮度调到 ").append(brightness).append("%");
        }
        if (brightness != null && colorTemp != null) {
            message.append("，");
        }
        if (colorTemp != null) {
            message.append("色温调到 ").append(colorTemp).append("K");
        }
        return message.toString();
    }

    private Map<String, Object> buildData(HomeAssistantState device, String power,
                                          Integer brightness, Integer colorTemp) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("entity_id", device.entityId());
        data.put("power", power);
        if (brightness != null) {
            data.put("brightness", brightness);
        }
        if (colorTemp != null) {
            data.put("color_temp", colorTemp);
        }
        return data;
    }

    private String stringArg(Map<String, Object> args, String key) {
        Object value = args.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private Integer intArg(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        throw new BusinessException(ResultCode.PARAM_ERROR, key + " 必须是数字");
    }
}
