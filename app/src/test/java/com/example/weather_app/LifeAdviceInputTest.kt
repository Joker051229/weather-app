package com.example.weather_app

import com.example.weather_app.model.AdviceScene
import com.example.weather_app.model.AdviceWeather
import com.example.weather_app.model.CityRef
import com.example.weather_app.model.CurrentConditions
import com.example.weather_app.model.DailyForecast
import com.example.weather_app.model.HourlyDetail
import com.example.weather_app.model.WeatherSnapshot
import com.example.weather_app.ui.advice.toAdviceInput
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

/** 拆分后仍应将当前城市的真实天气与当天日照信息交给建议接口。 */
class LifeAdviceInputTest {
    private val now = Instant.parse("2026-12-15T17:00:00Z").toEpochMilli()
    private val snapshot = WeatherSnapshot(
        snapshotId = "changsha-current", fetchedAt = now,
        currentExpiresAt = now + 1_800_000, forecastExpiresAt = now + 10_800_000,
        city = CityRef("openmeteo", "1815577", "长沙", latitude = 28.2, longitude = 112.97, timezone = "Asia/Shanghai"),
    )

    @Test
    fun inputUsesCityDateAndPreservesWeatherAndScene() {
        val weather = snapshot.copy(
            current = CurrentConditions(
                temperatureC = 12.0, feelsLikeC = 9.0, humidityPercent = 85.0,
                windSpeedMps = 4.0, conditionText = "阵雨", observedAt = now - 60_000,
            ),
            daily = listOf(
                DailyForecast("2026-12-15", sunshineHours = 8.0, uvIndex = 7.0),
                DailyForecast("2026-12-16", sunshineHours = 2.0, uvIndex = 1.0),
            ),
            hourly = listOf(
                HourlyDetail(now - 3_600_000, precipitationProbabilityPercent = 5.0),
                HourlyDetail(now + 3_600_000, precipitationProbabilityPercent = 80.0),
            ),
            alignedHourly = listOf(HourlyWeather(now, 12), HourlyWeather(now + 3_600_000, 6)),
        )

        val input = weather.toAdviceInput(AdviceScene.COMMUTE)

        assertEquals(weather.city.id, input.cityId)
        assertEquals(weather.snapshotId, input.snapshotId)
        assertEquals(now - 60_000, input.observedAt)
        assertEquals(AdviceScene.COMMUTE, input.scene)
        assertEquals(AdviceWeather(
            temperatureC = 12.0, feelsLikeC = 9.0, humidityPercent = 85.0, windSpeedMps = 4.0,
            condition = "阵雨", precipitationProbabilityPercent = 80.0,
            next24hMinC = 6.0, next24hMaxC = 12.0, sunshineHours = 2.0, uvIndex = 1.0,
        ), input.weather)
    }

    @Test
    fun missingWeatherRemainsUnknownInsteadOfInventingValues() {
        val input = snapshot.toAdviceInput(AdviceScene.OUTDOOR)

        assertEquals(AdviceWeather(), input.weather)
        assertEquals(snapshot.fetchedAt, input.observedAt)
        assertEquals(AdviceScene.OUTDOOR, input.scene)
    }
}
