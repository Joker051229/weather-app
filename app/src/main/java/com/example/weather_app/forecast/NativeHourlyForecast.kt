package com.example.weather_app.forecast

import com.example.weather_app.model.HourlyDetail
import com.example.weather_app.model.WeatherSnapshot

internal const val FORECAST_HOUR_MS = 3_600_000L

/** Presentation uses provider samples so time, temperature and condition stay in the same row. */
internal fun WeatherSnapshot.nextHourlyForecast(): List<HourlyDetail> {
    val start = maxOf(fetchedAt, current?.observedAt ?: fetchedAt)
    val end = start + 24 * FORECAST_HOUR_MS
    return hourly.filter { it.timeMillis in start..end && it.temperatureC?.isFinite() == true }
        .sortedBy { it.timeMillis }
        .distinctBy { it.timeMillis }
}
