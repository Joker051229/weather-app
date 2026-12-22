package com.example.weather_app.model

import com.example.weather_app.HourlyWeather

/** 天气事实与派生数据的规范模型（需求 7.3）。内部温度保留 Double，展示时再取整。 */
data class CurrentConditions(
    val temperatureC: Double? = null,
    val feelsLikeC: Double? = null,
    val humidityPercent: Double? = null,
    val windSpeedMps: Double? = null,
    val pressureHpa: Double? = null,
    val conditionCode: String? = null,
    val conditionText: String? = null,
    val isDay: Boolean? = null,
    val observedAt: Long,
    val visibilityMeters: Double? = null,
)

data class HourlyDetail(
    val timeMillis: Long,
    val temperatureC: Double? = null,
    val conditionCode: String? = null,
    val precipitationProbabilityPercent: Double? = null,
    val windSpeedMps: Double? = null,
)

data class DailyForecast(
    val date: String,
    val minC: Double? = null,
    val maxC: Double? = null,
    val conditionCode: String? = null,
    val conditionText: String? = null,
    val sunshineHours: Double? = null,
    val uvIndex: Double? = null,
    val sunriseMillis: Long? = null,
    val sunsetMillis: Long? = null,
)

data class AirQuality(val observedAt: Long, val usAqi: Double?, val pm25: Double?)

data class WeatherSnapshot(
    val snapshotId: String,
    val city: CityRef,
    val current: CurrentConditions? = null,
    val hourly: List<HourlyDetail> = emptyList(),
    val daily: List<DailyForecast> = emptyList(),
    val alignedHourly: List<HourlyWeather>? = null,
    val source: String = "open-meteo",
    val fetchedAt: Long,
    val currentExpiresAt: Long,
    val forecastExpiresAt: Long,
    val derived: Boolean = false,
    val schemaVersion: Int = SCHEMA_VERSION,
    val airQuality: AirQuality? = null,
) {
    companion object {
        const val SCHEMA_VERSION = 1
        const val CURRENT_TTL_MILLIS = 30 * 60 * 1000L
        const val FORECAST_TTL_MILLIS = 3 * 60 * 60 * 1000L
    }
}

enum class Freshness { FRESH, STALE }

data class CachedWeather(
    val snapshot: WeatherSnapshot,
    val ageMillis: Long,
    val freshness: Freshness,
)
