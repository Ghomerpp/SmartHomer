package com.smarthome.ai.dto.resp.weather;

public record WeatherSnapshot(
        String city,
        String province,
        String weather,
        int temperature,
        int feelsLike,
        int humidity,
        double precipitationMm,
        int windKph,
        String windDirection,
        int high,
        int low,
        int rainChance,
        String observedAt,
        boolean cached) {

    public WeatherSnapshot withCached(boolean value) {
        return new WeatherSnapshot(city, province, weather, temperature, feelsLike,
                humidity, precipitationMm, windKph, windDirection, high, low,
                rainChance, observedAt, value);
    }
}
