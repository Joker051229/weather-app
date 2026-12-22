package com.example.weather_app.forecast

import com.example.weather_app.model.HourlyDetail
import com.example.weather_app.model.WeatherSnapshot

internal const val FORECAST_HOUR_MS = 3_600_000L

/**
 * 筛出当前快照时间到 24 小时后的原始预报：过滤无温度记录、按时间排序、移除重复时刻。
 * 温度和天气代码始终来自同一条 HourlyDetail，供首页和趋势页保持一致。
 */
internal fun WeatherSnapshot.nextHourlyForecast(): List<HourlyDetail> {
    val start = maxOf(fetchedAt, current?.observedAt ?: fetchedAt)
    val end = start + 24 * FORECAST_HOUR_MS
    return hourly.filter { it.timeMillis in start..end && it.temperatureC?.isFinite() == true }
        .sortedBy { it.timeMillis }
        .distinctBy { it.timeMillis }
}
