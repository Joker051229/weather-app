package com.example.weather_app.data.repo

import com.example.weather_app.model.DailyForecast
import com.example.weather_app.model.DaySummary
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** 按城市时区将每日预报转换成首页日期、天气和温度范围，缺失值原样保留。 */
object DailyForecastMapper {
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

    private fun dayLabel(isoDate: String, today: LocalDate): String {
        val date = runCatching { LocalDate.parse(isoDate) }.getOrNull() ?: return isoDate
        return when (date) {
            today -> "今天"
            today.plusDays(1) -> "明天"
            else -> date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.CHINA)
        }
    }
}
