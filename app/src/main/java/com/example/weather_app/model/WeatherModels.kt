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

enum class HourRange(val label: String, val fromIndex: Int, val toIndex: Int) {
    ALL("0—24 小时", 0, 24),
    NEXT_6H("0—6 小时", 0, 6),
    H6_TO_12("6—12 小时", 6, 12),
    H12_TO_24("12—24 小时", 12, 24),
}

data class ForecastViewData(
    val allPoints: List<HourlyWeather>,
    val rangePoints: List<HourlyWeather>,
    val allDetails: List<HourlyDetail>,
    val rangeDetails: List<HourlyDetail>,
    val daily: List<DailyForecast>,
    val startMillis: Long,
    val timezone: String,
    val derived: Boolean,
    val range: HourRange,
)

/** 创新项「出行天气窗口」的结果模型（规则由创新模块负责，这里只定义契约）。 */
data class TravelWindow(
    val startMillis: Long,
    val endMillis: Long,
    val reason: String,
    val snapshotId: String,
)

data class UserPreferences(
    val comfortableMinC: Double = 15.0,
    val comfortableMaxC: Double = 28.0,
    val currentCityId: String? = null,
)

data class QueryHistory(
    val id: Long = 0,
    val cityId: String?,
    val city: CityRef,
    val queriedAt: Long,
    val temperatureC: Double? = null,
    val source: String,
)

enum class ClearScope { CACHE, HISTORY }
