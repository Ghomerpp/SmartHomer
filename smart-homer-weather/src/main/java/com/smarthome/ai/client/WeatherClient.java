package com.smarthome.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.config.WeatherProperties;
import com.smarthome.ai.dto.resp.weather.WeatherSnapshot;
import com.smarthome.ai.entity.weather.WeatherCity;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * 天气数据客户端：按城市坐标调用 wttr.in，返回统一结构。
 */
@Component
public class WeatherClient {

    private static final Logger log = LoggerFactory.getLogger(WeatherClient.class);

    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final WeatherProperties properties;

    public WeatherClient(@Qualifier("weatherHttpClient") OkHttpClient httpClient,
                         ObjectMapper objectMapper,
                         WeatherProperties properties) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public WeatherSnapshot fetch(WeatherCity city) {
        HttpUrl url = HttpUrl.get(properties.getBaseUrl())
                .newBuilder()
                .addPathSegment(city.getLatitude().toPlainString() + ","
                        + city.getLongitude().toPlainString())
                .addQueryParameter("format", "j1")
                .addQueryParameter("lang", "zh")
                .build();
        Request request = new Request.Builder().url(url).get().build();
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE,
                        "天气服务返回异常: HTTP " + response.code());
            }
            JsonNode root = objectMapper.readTree(response.body().string());
            return parse(city, root);
        } catch (IOException e) {
            log.warn("天气接口调用失败: city={}, reason={}", city.getNameZh(), e.getMessage());
            throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "天气服务暂时不可用", e);
        }
    }

    private WeatherSnapshot parse(WeatherCity city, JsonNode root) {
        JsonNode current = root.path("current_condition").path(0);
        if (current.isMissingNode()) {
            throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "天气数据格式异常");
        }
        JsonNode today = root.path("weather").path(0);
        int code = current.path("weatherCode").asInt(-1);
        String description = current.path("weatherDesc").path(0).path("value").asText("");
        int rainChance = 0;
        for (JsonNode hour : today.path("hourly")) {
            rainChance = Math.max(rainChance, hour.path("chanceofrain").asInt(0));
        }
        int temperature = current.path("temp_C").asInt(0);
        return new WeatherSnapshot(
                city.getNameZh(),
                city.getProvince(),
                weatherText(code, description),
                temperature,
                current.path("FeelsLikeC").asInt(temperature),
                current.path("humidity").asInt(0),
                current.path("precipMM").asDouble(0),
                current.path("windspeedKmph").asInt(0),
                windDirection(current.path("winddir16Point").asText("")),
                today.path("maxtempC").asInt(temperature),
                today.path("mintempC").asInt(temperature),
                rainChance,
                current.path("observation_time").asText(""),
                false);
    }

    private String weatherText(int code, String description) {
        String text = switch (code) {
            case 113 -> "晴";
            case 116 -> "多云";
            case 119, 122 -> "阴";
            case 143 -> "薄雾";
            case 176 -> "局部有雨";
            case 179 -> "局部有雪";
            case 182 -> "雨夹雪";
            case 185 -> "冻毛毛雨";
            case 200 -> "雷雨";
            case 227 -> "吹雪";
            case 230 -> "暴风雪";
            case 248 -> "雾";
            case 260 -> "冻雾";
            case 263 -> "毛毛雨";
            case 266, 293, 296 -> "小雨";
            case 281 -> "冻毛毛雨";
            case 284 -> "冻雨";
            case 299, 302 -> "中雨";
            case 305, 308 -> "大雨";
            case 311 -> "小冻雨";
            case 314 -> "冻雨";
            case 317, 320 -> "雨夹雪";
            case 323, 326 -> "小雪";
            case 329, 332 -> "中雪";
            case 335, 338 -> "大雪";
            case 350, 374 -> "冰粒";
            case 353 -> "小阵雨";
            case 356 -> "中阵雨";
            case 359 -> "暴雨";
            case 362, 365 -> "阵雨夹雪";
            case 368, 371 -> "阵雪";
            case 377 -> "冰粒";
            case 386 -> "雷阵雨";
            case 389 -> "强雷雨";
            case 392 -> "雷阵雪";
            case 395 -> "强雷阵雪";
            default -> null;
        };
        if (text != null) {
            return text;
        }
        return switch (description) {
            case "Sunny", "Clear" -> "晴";
            case "Partly cloudy" -> "多云";
            case "Cloudy", "Overcast" -> "阴";
            case "Mist" -> "薄雾";
            case "Fog" -> "雾";
            case "Haze" -> "霾";
            case "Smoky haze" -> "烟霾";
            case "Patchy rain nearby", "Patchy rain possible" -> "局部有雨";
            case "Light rain", "Light rain shower" -> "小雨";
            case "Moderate rain" -> "中雨";
            case "Heavy rain", "Torrential rain shower" -> "大雨";
            case "Light snow", "Light snow showers" -> "小雪";
            case "Moderate snow" -> "中雪";
            case "Heavy snow" -> "大雪";
            case "Thundery outbreaks possible" -> "可能有雷雨";
            case "Blizzard" -> "暴风雪";
            default -> description.isBlank() ? "天气状况未知" : description;
        };
    }

    private String windDirection(String point) {
        if (point == null) {
            return "";
        }
        return switch (point.toUpperCase()) {
            case "N" -> "北";
            case "NNE" -> "北偏东";
            case "NE" -> "东北";
            case "ENE" -> "东偏北";
            case "E" -> "东";
            case "ESE" -> "东偏南";
            case "SE" -> "东南";
            case "SSE" -> "南偏东";
            case "S" -> "南";
            case "SSW" -> "南偏西";
            case "SW" -> "西南";
            case "WSW" -> "西偏南";
            case "W" -> "西";
            case "WNW" -> "西偏北";
            case "NW" -> "西北";
            case "NNW" -> "北偏西";
            default -> "";
        };
    }
}
