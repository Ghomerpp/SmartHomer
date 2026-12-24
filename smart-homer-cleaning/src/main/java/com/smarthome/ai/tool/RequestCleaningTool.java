package com.smarthome.ai.tool;

import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.security.DeviceScopeContext;
import com.smarthome.ai.dto.resp.cleaning.CleaningRequestView;
import com.smarthome.ai.service.cleaning.CleaningService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

/**
 * 住客清洁服务工具：把当前房间登记为待清洁，清洁工端按请求时间处理。
 */
@Component
public class RequestCleaningTool implements BaseTool {

    private static final Logger log = LoggerFactory.getLogger(RequestCleaningTool.class);

    private static final String PARAMETERS_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "note": {
                  "type": "string",
                  "description": "住客特殊要求，例如不要动柜子里的物品、更换新毛巾牙刷、换床单、补充用品等，可选"
                },
                "scheduled_at": {
                  "type": "string",
                  "description": "预约清洁时间，格式 yyyy-MM-dd HH:mm；不传表示立即清洁"
                }
              }
            }
            """;

    private static final List<DateTimeFormatter> SCHEDULE_FORMATTERS = List.of(
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ISO_LOCAL_DATE_TIME);

    private final CleaningService cleaningService;

    public RequestCleaningTool(CleaningService cleaningService) {
        this.cleaningService = cleaningService;
    }

    @Override
    public String getToolName() {
        return "request_cleaning";
    }

    @Override
    public String getToolDescription() {
        return "住客请求打扫/清洁/收拾房间时调用，只对当前房间生效，会把当前房间标记为待清洁。"
                + "住客的特殊要求（如不要动柜子里的物品、更换新毛巾牙刷、换床单等）必须放入 note。"
                + "清洁服务时间仅限每天 08:00-22:00。"
                + "可以带预约清洁时间 scheduled_at（yyyy-MM-dd HH:mm），不传表示立即清洁。";
    }

    @Override
    public String getParametersSchema() {
        return PARAMETERS_SCHEMA;
    }

    @Override
    public ToolResult execute(Map<String, Object> args) {
        Long roomId = DeviceScopeContext.currentRoomId();
        if (roomId == null) {
            return ToolResult.failure("清洁服务只能在当前房间内请求");
        }
        String note = args == null ? null : stringArg(args, "note");
        LocalDateTime scheduledAt;
        try {
            scheduledAt = args == null ? null : parseScheduledAt(stringArg(args, "scheduled_at"));
        } catch (DateTimeParseException e) {
            return ToolResult.failure("预约清洁时间格式不正确，请使用 yyyy-MM-dd HH:mm");
        }
        try {
            CleaningRequestView request = cleaningService.requestForRoom(roomId, "GUEST", note, scheduledAt);
            String message = request.scheduledAt() != null
                    ? "已预约清洁服务，房间 " + request.roomNo() + " 将于 "
                            + request.scheduledAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                            + " 安排清洁。"
                    : "已提交清洁服务，房间 " + request.roomNo()
                            + " 已进入待清洁状态，客房服务会尽快处理。";
            if (StringUtils.hasText(note)) {
                message += "已记录备注：" + note + "。";
            }
            return ToolResult.success(message, request);
        } catch (BusinessException e) {
            log.warn("request_cleaning 执行失败: {}", e.getMessage());
            return ToolResult.failure(e.getMessage());
        }
    }

    private LocalDateTime parseScheduledAt(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        String text = value.trim().replace('/', '-');
        for (DateTimeFormatter formatter : SCHEDULE_FORMATTERS) {
            try {
                return LocalDateTime.parse(text, formatter);
            } catch (DateTimeParseException ignored) {
                // try next format
            }
        }
        throw new DateTimeParseException("unsupported time format", text, 0);
    }

    private String stringArg(Map<String, Object> args, String key) {
        Object value = args.get(key);
        return value == null || !StringUtils.hasText(String.valueOf(value))
                ? null : String.valueOf(value).trim();
    }
}
