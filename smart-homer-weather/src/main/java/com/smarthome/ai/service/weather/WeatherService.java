package com.smarthome.ai.service.weather;

import com.smarthome.ai.dto.resp.weather.WeatherSnapshot;
import com.smarthome.ai.entity.weather.WeatherCity;

import java.util.List;

public interface WeatherService {

    List<WeatherCity> findCities(String city, String province);

    WeatherSnapshot getWeather(WeatherCity city);
}
