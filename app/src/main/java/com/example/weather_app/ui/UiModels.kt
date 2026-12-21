package com.example.weather_app.ui

import com.example.weather_app.HourlyWeather
import com.example.weather_app.data.repo.WeatherLoad
import com.example.weather_app.forecast.WindScale
import com.example.weather_app.forecast.nextHourlyForecast
import com.example.weather_app.model.DaySummary
import com.example.weather_app.model.Freshness
import com.example.weather_app.model.WeatherSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/** 首页展示模型：缺失指标保持 null，由 UI 显示「暂无」，不用 0 当哨兵。 */
data class HomeViewData(
    val cityName: String,
    val adminHint: String?,
    val temperatureC: Int?,
    val condition: String,
    val feelsLikeC: Int?,
    val humidityPercent: Int?,
    val windLevel: Int?,
    val windSpeedMps: Double?,
    val pressureHpa: Int?,
    val highC: Int?,
    val lowC: Int?,
    val timezone: String,
    val hourly: List<HourlyWeather>,
    val hourlyConditions: Map<Long, String>,
    val days: List<DaySummary>,
    val source: String,
    val updatedLabel: String,
    val freshness: Freshness,
    val derivedNote: String?,
    val snapshotId: String,
    val isDay: Boolean?,
    val localSaveFailed: Boolean,
    val nativeHourly: List<HourlyWeather> = emptyList(),
) {
    companion object {
        fun from(snapshot: WeatherSnapshot, load: WeatherLoad): HomeViewData {
            val current = snapshot.current
            val upcoming = snapshot.nextHourlyForecast()
            val days = com.example.weather_app.data.repo.LegacyMapper.daySummaries(
                daily = snapshot.daily,
                timezone = snapshot.city.timezone,
                nowMillis = snapshot.fetchedAt,
            )
            val today = days.firstOrNull()
            return HomeViewData(
                cityName = snapshot.city.name,
                adminHint = snapshot.city.adminArea,
                temperatureC = current?.temperatureC?.roundToInt(),
                condition = current?.conditionText ?: "未知天气",
                feelsLikeC = current?.feelsLikeC?.roundToInt(),
                humidityPercent = current?.humidityPercent?.roundToInt(),
                windLevel = WindScale.beaufortLevel(current?.windSpeedMps),
                windSpeedMps = current?.windSpeedMps?.takeIf { it.isFinite() && it >= 0 },
                pressureHpa = current?.pressureHpa?.roundToInt(),
                highC = today?.maxC?.roundToInt(),
                lowC = today?.minC?.roundToInt(),
                timezone = snapshot.city.timezone,
                hourly = upcoming.map { HourlyWeather(it.timeMillis, requireNotNull(it.temperatureC).roundToInt()) },
                hourlyConditions = upcoming.mapNotNull { detail ->
                    detail.conditionCode?.let { code ->
                        detail.timeMillis to com.example.weather_app.forecast.WeatherCodes.of(code).text
                    }
                }.toMap(),
                days = days,
                source = snapshot.source,
                updatedLabel = formatTime(snapshot.fetchedAt, snapshot.city.timezone),
                freshness = load.freshness,
                derivedNote = null,
                snapshotId = snapshot.snapshotId,
                isDay = current?.isDay,
                localSaveFailed = load.localSaveFailed,
                nativeHourly = snapshot.hourly.mapNotNull { hour -> hour.temperatureC?.let { HourlyWeather(hour.timeMillis, it.roundToInt()) } },
            )
        }

        private fun formatTime(millis: Long, timezone: String): String {
            val pattern = SimpleDateFormat("M月d日 HH:mm", Locale.CHINA)
            runCatching { pattern.timeZone = TimeZone.getTimeZone(timezone) }
            return pattern.format(Date(millis))
        }
    }
}

enum class WeatherPhase { EMPTY, LOADING, READY, ERROR }

data class WeatherUiState(
    val phase: WeatherPhase = WeatherPhase.EMPTY,
    val home: HomeViewData? = null,
    val refreshing: Boolean = false,
    val error: String? = null,
    val errorRetryable: Boolean = false,
    val trendAvailable: Boolean = false,
    /** 非阻断提示（例如刷新过快），显示在首页来源行下方。 */
    val hint: String? = null,
)

data class CityUiState(
    val cities: List<com.example.weather_app.model.CityRef> = emptyList(),
    val currentId: String? = null,
    val query: String = "",
    val candidates: List<com.example.weather_app.model.CityRef> = emptyList(),
    val searching: Boolean = false,
    val searchError: String? = null,
    val message: String? = null,
    val savedIds: Set<String> = emptySet(),
    /** cityId → 缓存摘要（温度 · 状态 · 更新时间），无缓存则不含该键。 */
    val summaries: Map<String, String> = emptyMap(),
)
