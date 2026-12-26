package com.smarthome.ai.tool;

import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.security.DeviceScopeContext;
import com.smarthome.ai.dto.resp.menu.MenuDishView;
import com.smarthome.ai.dto.resp.menu.MenuQueryResult;
import com.smarthome.ai.service.menu.MenuQueryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 电子菜单查询工具：让模型实时查询菜品、价格和图片，用于回答菜单问题和展示菜品图片。
 */
@Component
public class QueryMenuTool implements BaseTool {

    private static final Logger log = LoggerFactory.getLogger(QueryMenuTool.class);
    private static final long DEFAULT_HOTEL_ID = 1L;
    private static final int MAX_LIMIT = 50;

    private static final String PARAMETERS_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "weekday": {
                  "type": "string",
                  "description": "星期筛选：今天/today、周一至周日或 1-7。不传时：有 keyword 搜索全部七天菜单，否则默认今天"
                },
                "meal": {
                  "type": "string",
                  "description": "餐段：早餐、午餐、晚餐，可选"
                },
                "category": {
                  "type": "string",
                  "description": "分类关键词，例如 泰式、甜品、海鲜、主菜、中式点心，可选"
                },
                "keyword": {
                  "type": "string",
                  "description": "菜品名称或关键词，例如 宫保鸡丁、招牌、冬阴功，可选"
                },
                "limit": {
                  "type": "integer",
                  "minimum": 1,
                  "maximum": 50,
                  "description": "最多返回多少道菜，默认 30"
                }
              }
            }
            """;

    private final MenuQueryService menuQueryService;

    public QueryMenuTool(MenuQueryService menuQueryService) {
        this.menuQueryService = menuQueryService;
    }

    @Override
    public String getToolName() {
        return "query_menu";
    }

    @Override
    public String getToolDescription() {
        return "查询酒店实时电子菜单（菜品名称、价格、标签、餐段、分类、图片地址）。"
                + "用户询问今天/某天菜单、早餐/午餐/晚餐、某分类有什么菜、某道菜的价格/介绍/长什么样/图片时使用。"
                + "如果用户想看某道菜的样子，必须使用查询结果中返回的 imageUrl 输出 Markdown 图片语法；"
                + "不要编造图片地址，没有图片时如实说明。";
    }

    @Override
    public String getParametersSchema() {
        return PARAMETERS_SCHEMA;
    }

    @Override
    public ToolResult execute(Map<String, Object> args) {
        Long hotelId = DeviceScopeContext.currentHotelId();
        if (hotelId == null) {
            hotelId = DEFAULT_HOTEL_ID;
        }
        String weekday = stringArg(args, "weekday");
        String meal = stringArg(args, "meal");
        String category = stringArg(args, "category");
        String keyword = stringArg(args, "keyword");
        Integer limitArg = intArg(args, "limit");
        int limit = limitArg == null || limitArg <= 0 ? 30 : Math.min(limitArg, MAX_LIMIT);
        try {
            MenuQueryResult result = menuQueryService.query(
                    hotelId, weekday, meal, category, keyword, limit);
            List<MenuDishView> items = result.items();
            if (items.isEmpty()) {
                return ToolResult.success("没有找到符合条件的菜品，请如实告知用户。", Map.of(
                        "total", 0,
                        "items", List.of()));
            }
            String message = "已查询到 " + result.total() + " 道符合条件的菜品，当前返回 " + items.size() + " 道。"
                    + "回答必须基于这些菜品信息；用户询问某道菜长什么样/要图片时，"
                    + "必须使用对应 imageUrl 的 Markdown 图片语法：![菜名](imageUrl)。"
                    + "imageUrl 只能使用结果中返回的地址，不能编造；hasImage=false 的菜品要说明暂无图片。";
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("total", result.total());
            data.put("items", items);
            return ToolResult.success(message, data);
        } catch (BusinessException e) {
            return ToolResult.failure(e.getMessage());
        } catch (Exception e) {
            log.warn("query_menu 执行失败: {}", e.getMessage());
            return ToolResult.failure("菜单查询失败，请稍后再试");
        }
    }

    private String stringArg(Map<String, Object> args, String key) {
        if (args == null) {
            return null;
        }
        Object value = args.get(key);
        return value == null || !StringUtils.hasText(String.valueOf(value))
                ? null : String.valueOf(value).trim();
    }

    private Integer intArg(Map<String, Object> args, String key) {
        if (args == null) {
            return null;
        }
        Object value = args.get(key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value != null && StringUtils.hasText(String.valueOf(value))) {
            try {
                return Integer.parseInt(String.valueOf(value).trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
