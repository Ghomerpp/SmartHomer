package com.smarthome.ai.service;

import com.smarthome.ai.dto.resp.WeatherSnapshot;
import com.smarthome.ai.entity.WeatherCity;

import java.util.List;

public interface WeatherService {

    List<WeatherCity> findCities(String city, String province);

    WeatherSnapshot getWeather(WeatherCity city);
}
