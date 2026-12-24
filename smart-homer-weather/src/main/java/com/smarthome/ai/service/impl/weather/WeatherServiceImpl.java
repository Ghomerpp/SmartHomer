package com.smarthome.ai.service.impl.weather;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.client.WeatherClient;
import com.smarthome.ai.config.WeatherProperties;
import com.smarthome.ai.dto.resp.weather.WeatherSnapshot;
import com.smarthome.ai.entity.weather.WeatherCity;
import com.smarthome.ai.mapper.weather.WeatherCityMapper;
import com.smarthome.ai.service.weather.WeatherService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class WeatherServiceImpl implements WeatherService {

    private static final Logger log = LoggerFactory.getLogger(WeatherServiceImpl.class);
    private static final String CACHE_PREFIX = "weather:city:";

    private final WeatherCityMapper cityMapper;
    private final WeatherClient weatherClient;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final WeatherProperties properties;

    public WeatherServiceImpl(WeatherCityMapper cityMapper,
                              WeatherClient weatherClient,
                              StringRedisTemplate redisTemplate,
                              ObjectMapper objectMapper,
                              WeatherProperties properties) {
        this.cityMapper = cityMapper;
        this.weatherClient = weatherClient;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    @Override
    public List<WeatherCity> findCities(String city, String province) {
        if (!StringUtils.hasText(city)) {
            return List.of();
        }
        String raw = city.trim();
        String base = stripSuffix(raw);
        String provinceRaw = StringUtils.hasText(province) ? province.trim() : null;
        String provinceBase = provinceRaw == null ? null : stripSuffix(provinceRaw);

        List<WeatherCity> matches = query(raw, base, provinceRaw, provinceBase, false);
        if (matches.isEmpty()) {
            matches = query(raw, base, provinceRaw, provinceBase, true);
        }
        if (matches.isEmpty()) {
            return List.of();
        }

        List<WeatherCity> exact = matches.stream()
                .filter(item -> raw.equals(item.getNameZh())
                        || base.equals(item.getNameZh())
                        || (base + "市").equals(item.getNameZh()))
                .toList();
        List<WeatherCity> chosen = exact.isEmpty() ? matches : exact;
        return dedupe(chosen);
    }

    private List<WeatherCity> query(String raw, String base, String provinceRaw,
                                    String provinceBase, boolean fuzzy) {
        LambdaQueryWrapper<WeatherCity> wrapper = new LambdaQueryWrapper<WeatherCity>()
                .eq(WeatherCity::getEnabled, 1);
        if (fuzzy) {
            wrapper.and(w -> w.like(WeatherCity::getNameZh, base)
                    .or().like(WeatherCity::getCityName, base));
        } else {
            wrapper.and(w -> w.eq(WeatherCity::getNameZh, raw)
                    .or().eq(WeatherCity::getNameZh, base)
                    .or().eq(WeatherCity::getNameZh, base + "市")
                    .or().eq(WeatherCity::getNameZh, base + "地区")
                    .or().eq(WeatherCity::getCityName, base)
                    .or().eq(WeatherCity::getCityName, base + "市"));
        }
        if (provinceRaw != null) {
            wrapper.and(w -> w.eq(WeatherCity::getProvince, provinceRaw)
                    .or().eq(WeatherCity::getProvince, provinceBase)
                    .or().eq(WeatherCity::getProvince, provinceBase + "省")
                    .or().eq(WeatherCity::getProvince, provinceBase + "市"));
        }
        List<WeatherCity> rows = cityMapper.selectList(wrapper.last("LIMIT 20"));
        return rows == null ? List.of() : rows;
    }

    @Override
    public WeatherSnapshot getWeather(WeatherCity city) {
        String key = CACHE_PREFIX + city.getLocationId();
        try {
            String cached = redisTemplate.opsForValue().get(key);
            if (StringUtils.hasText(cached)) {
                WeatherSnapshot snapshot = objectMapper.readValue(cached, WeatherSnapshot.class);
                log.info("天气缓存命中: city={}, key={}", city.getNameZh(), key);
                return snapshot.withCached(true);
            }
        } catch (Exception e) {
            log.warn("读取天气缓存失败，将回源接口: {}", e.getMessage());
        }

        WeatherSnapshot snapshot = weatherClient.fetch(city);
        try {
            redisTemplate.opsForValue().set(key,
                    objectMapper.writeValueAsString(snapshot),
                    Duration.ofHours(Math.max(1, properties.getCacheHours())));
        } catch (Exception e) {
            log.warn("写入天气缓存失败: {}", e.getMessage());
        }
        log.info("天气缓存回源: city={}, key={}", city.getNameZh(), key);
        return snapshot;
    }

    private List<WeatherCity> dedupe(List<WeatherCity> rows) {
        Map<String, WeatherCity> unique = new LinkedHashMap<>();
        for (WeatherCity row : rows) {
            String key = row.getLocationId() == null
                    ? row.getProvince() + "|" + row.getNameZh() : row.getLocationId();
            unique.putIfAbsent(key, row);
        }
        return new ArrayList<>(unique.values());
    }

    private String stripSuffix(String value) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        String result = value.trim();
        for (String suffix : List.of("特别行政区", "自治区", "地区", "省", "市")) {
            if (result.length() > suffix.length() && result.endsWith(suffix)) {
                result = result.substring(0, result.length() - suffix.length());
                break;
            }
        }
        return result;
    }
}
