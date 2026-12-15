package com.example.weather_app.data.repo

import com.example.weather_app.core.AppResult
import com.example.weather_app.forecast.HourlyAligner
import com.example.weather_app.forecast.WindScale
import com.example.weather_app.model.CityRef
import com.example.weather_app.model.DailyForecast
import com.example.weather_app.model.DaySummary
import com.example.weather_app.model.WeatherSnapshot
import com.example.weather_app.CityWeather
import com.example.weather_app.WeatherScreenData
import kotlin.math.roundToInt
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * 规范模型 ↔ 旧页面模型（需求 6.7）。
 *
 * 只在首页必需指标齐全时生成 [WeatherScreenData]，缺项返回 null，
 * 由上层走「暂无 + 可用指标」分支，绝不往旧 Int 字段塞哨兵值。
 */
object LegacyMapper {

    fun toScreenData(snapshot: WeatherSnapshot): WeatherScreenData? {
        val current = snapshot.current ?: return null
        val temperature = current.temperatureC ?: return null
        val feelsLike = current.feelsLikeC ?: return null
        val humidity = current.humidityPercent ?: return null
        val windSpeed = current.windSpeedMps ?: return null
        val pressure = current.pressureHpa ?: return null
        val windLevel = WindScale.beaufortLevel(windSpeed) ?: return null
        val points = snapshot.alignedHourly ?: return null
        if (points.size != HourlyAligner.POINT_COUNT) return null

        val condition = current.conditionText ?: "未知天气"
        val days = snapshot.daily.mapNotNull { it.toCityWeather(snapshot.city.timezone) }
        val today = days.firstOrNull()

        return WeatherScreenData(
            city = CityWeather(
                name = snapshot.city.name,
                temperature = temperature.roundToInt(),
                condition = condition,
                high = today?.high ?: temperature.roundToInt(),
                low = today?.low ?: temperature.roundToInt(),
            ),
            feelsLike = feelsLike.roundToInt(),
            humidity = humidity.roundToInt(),
            windLevel = windLevel,
            pressure = pressure.roundToInt(),
            hourlyForecast = points,
            dailyForecast = days,
        )
    }

    fun daySummaries(daily: List<DailyForecast>, timezone: String, nowMillis: Long): List<DaySummary> {
        val zone = runCatching { ZoneId.of(timezone) }.getOrDefault(ZoneId.systemDefault())
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        return daily.map { day ->
            DaySummary(
                date = day.date,
                label = dayLabel(day.date, today),
                condition = day.conditionText ?: "未知天气",
                minC = day.minC,
                maxC = day.maxC,
            )
        }
    }

    private fun DailyForecast.toCityWeather(timezone: String): CityWeather? {
        val high = maxC ?: return null
        val low = minC ?: return null
        if (high < low) return null
        val zone = runCatching { ZoneId.of(timezone) }.getOrDefault(ZoneId.systemDefault())
        val label = runCatching {
            LocalDate.parse(date).format(DateTimeFormatter.ofPattern("M月d日"))
        }.getOrDefault(date)
        return CityWeather(
            name = label,
            temperature = ((high + low) / 2).roundToInt(),
            condition = conditionText ?: "未知天气",
            high = high.roundToInt(),
            low = low.roundToInt(),
        )
    }

    private fun dayLabel(isoDate: String, today: LocalDate): String {
        val date = runCatching { LocalDate.parse(isoDate) }.getOrNull() ?: return isoDate
        return when (date) {
            today -> "今天"
            today.plusDays(1) -> "明天"
            else -> date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.CHINA)
        }
    }

    fun roundedOrNull(value: Double?): Int? = value?.let { if (it.isFinite()) it.roundToInt() else null }

    fun summarizeCondition(snapshot: WeatherSnapshot): String =
        snapshot.current?.conditionText ?: "未知天气"

    fun cityLabel(city: CityRef): String = city.displayLabel
}
