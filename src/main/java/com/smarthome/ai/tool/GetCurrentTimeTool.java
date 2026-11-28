package com.smarthome.ai.tool;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 实时时间工具：提供当前日期、时间和星期，供营业时间、菜单档期等时间相关问题使用。
 */
@Component
public class GetCurrentTimeTool implements BaseTool {

    private static final String DEFAULT_ZONE = "Asia/Shanghai";

    private static final String PARAMETERS_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "timezone": {
                  "type": "string",
                  "description": "IANA 时区，例如 Asia/Shanghai；不填默认北京时间"
                }
              }
            }
            """;

    @Override
    public String getToolName() {
        return "get_current_time";
    }

    @Override
    public String getToolDescription() {
        return "获取当前日期、时间和星期。"
                + "用户询问现在几点、今天几号、今天星期几，或需要判断餐厅/设施是否在营业时间时使用。";
    }

    @Override
    public String getParametersSchema() {
        return PARAMETERS_SCHEMA;
    }

    @Override
    public ToolResult execute(Map<String, Object> args) {
        String timezone = stringArg(args, "timezone");
        ZoneId zone;
        try {
            zone = ZoneId.of(StringUtils.hasText(timezone) ? timezone.trim() : DEFAULT_ZONE);
        } catch (Exception e) {
            zone = ZoneId.of(DEFAULT_ZONE);
        }

        ZonedDateTime now = ZonedDateTime.now(zone);
        String weekday = now.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.CHINA);
        String date = String.format("%d年%d月%d日", now.getYear(), now.getMonthValue(), now.getDayOfMonth());
        String time = String.format("%02d:%02d", now.getHour(), now.getMinute());
        String offset = now.getOffset().getId().replace("Z", "+00:00");

        String message = "现在是 " + date + " " + weekday + " " + time
                + "（" + zone.getId() + "，UTC" + offset + "）。";

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", date);
        data.put("time", time);
        data.put("weekday", weekday);
        data.put("timezone", zone.getId());
        data.put("utcOffset", offset);
        data.put("iso", now.toOffsetDateTime().toString());
        return ToolResult.success(message, data);
    }

    private String stringArg(Map<String, Object> args, String key) {
        Object value = args.get(key);
        return value == null ? null : String.valueOf(value);
    }
}
