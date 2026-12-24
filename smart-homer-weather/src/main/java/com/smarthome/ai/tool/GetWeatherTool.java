package com.smarthome.ai.tool;

import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.dto.resp.weather.WeatherSnapshot;
import com.smarthome.ai.entity.weather.WeatherCity;
import com.smarthome.ai.service.weather.WeatherService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 天气工具：按城市名查询当天实时天气与温度范围，结果由 Redis 缓存 6 小时。
 */
@Component
public class GetWeatherTool implements BaseTool {

    private static final Logger log = LoggerFactory.getLogger(GetWeatherTool.class);

    private static final String PARAMETERS_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "city": {
                  "type": "string",
                  "description": "城市名，例如：北京、杭州、上海市朝阳区"
                },
                "province": {
                  "type": "string",
                  "description": "省份或直辖市，可选；用于区分同名地点"
                }
              },
              "required": ["city"]
            }
            """;

    private final WeatherService weatherService;

    public GetWeatherTool(WeatherService weatherService) {
        this.weatherService = weatherService;
    }

    @Override
    public String getToolName() {
        return "get_weather";
    }

    @Override
    public String getToolDescription() {
        return "查询中国城市当天的实时天气和温度范围。"
                + "用户询问天气、是否下雨、穿什么、适不适合出门时使用。"
                + "不知道城市时先问用户，不要编造天气。";
    }

    @Override
    public String getParametersSchema() {
        return PARAMETERS_SCHEMA;
    }

    @Override
    public ToolResult execute(Map<String, Object> args) {
        String city = stringArg(args, "city");
        String province = stringArg(args, "province");
        if (!StringUtils.hasText(city)) {
            return ToolResult.failure("请告诉我城市名，例如北京或杭州");
        }

        List<WeatherCity> cities = weatherService.findCities(city, province);
        if (cities.isEmpty()) {
            return ToolResult.failure("没有找到「" + city + "」这个城市，请确认城市名");
        }
        if (cities.size() > 1) {
            String candidates = cities.stream()
                    .limit(6)
                    .map(item -> (item.getProvince() == null ? "" : item.getProvince())
                            + item.getNameZh())
                    .distinct()
                    .collect(Collectors.joining("、"));
            return ToolResult.failure("找到多个同名地点：" + candidates
                    + "，请补充省份后再查，例如“北京市朝阳区”");
        }

        try {
            WeatherSnapshot snapshot = weatherService.getWeather(cities.get(0));
            return ToolResult.success(buildMessage(snapshot), buildData(snapshot));
        } catch (BusinessException e) {
            log.warn("查询天气失败: city={}, reason={}", city, e.getMessage());
            return ToolResult.failure(e.getMessage());
        }
    }

    private String buildMessage(WeatherSnapshot weather) {
        return weather.city() + "今天" + weather.weather()
                + "，" + weather.low() + "~" + weather.high() + "℃"
                + "，当前 " + weather.temperature() + "℃"
                + "，体感 " + weather.feelsLike() + "℃"
                + "，湿度 " + weather.humidity() + "%"
                + "，" + weather.windDirection() + "风 " + weather.windKph() + "km/h"
                + "，降水概率 " + weather.rainChance() + "%。";
    }

    private Map<String, Object> buildData(WeatherSnapshot weather) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("city", weather.city());
        data.put("province", weather.province());
        data.put("weather", weather.weather());
        data.put("temperature", weather.temperature());
        data.put("feelsLike", weather.feelsLike());
        data.put("humidity", weather.humidity());
        data.put("precipitationMm", weather.precipitationMm());
        data.put("windKph", weather.windKph());
        data.put("windDirection", weather.windDirection());
        data.put("high", weather.high());
        data.put("low", weather.low());
        data.put("rainChance", weather.rainChance());
        data.put("observedAt", weather.observedAt());
        data.put("cached", weather.cached());
        return data;
    }

    private String stringArg(Map<String, Object> args, String key) {
        Object value = args.get(key);
        return value == null ? null : String.valueOf(value);
    }
}
