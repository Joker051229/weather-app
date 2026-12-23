package com.example.weather_app

import com.example.weather_app.forecast.nextHourlyForecast
import com.example.weather_app.model.HourlyDetail
import com.example.weather_app.model.WeatherSnapshot
import com.example.weather_app.model.CityRef
import com.example.weather_app.ui.forecast.temperatureIndexAt
import com.example.weather_app.ui.forecast.dailyHourlyForecast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.example.weather_app.data.repo.WeatherLoad
import com.example.weather_app.model.Freshness
import com.example.weather_app.ui.HomeViewData

class HourlyForecastTest {
    @Test
    fun displayedHourlyValuesUseMatchingNativeTimesAndConditions() {
        val start = 1_800_000L
        val city = com.example.weather_app.model.CityRef("openmeteo", "1815577", "长沙市",
            latitude = 28.20, longitude = 112.97, timezone = "Asia/Shanghai")
        val snapshot = com.example.weather_app.model.WeatherSnapshot(
            snapshotId = "changsha", city = city, fetchedAt = start,
            currentExpiresAt = start, forecastExpiresAt = start,
            hourly = listOf(
                com.example.weather_app.model.HourlyDetail(0, 24.0, "0"),
                com.example.weather_app.model.HourlyDetail(3_600_000, 9.0, "61"),
                com.example.weather_app.model.HourlyDetail(3_600_000, 20.0, "0"),
                com.example.weather_app.model.HourlyDetail(7_200_000, 12.0, "3"),
            ),
            alignedHourly = listOf(HourlyWeather(start, 27), HourlyWeather(start + 3_600_000, 21)),
        )
        val home = HomeViewData.from(snapshot, WeatherLoad(snapshot, Freshness.FRESH, 0, false))
        assertEquals(listOf(HourlyWeather(3_600_000, 9), HourlyWeather(7_200_000, 12)), home.hourly)
        assertEquals(com.example.weather_app.forecast.WeatherCodes.of("61").text, home.hourlyConditions[3_600_000L])
    }

    @Test
    fun chartSelectionFindsNearestHourAndClampsOutsideChart() {
        assertEquals(0, temperatureIndexAt(-10f, 240f, 25))
        assertEquals(12, temperatureIndexAt(120f, 240f, 25))
        assertEquals(13, temperatureIndexAt(126f, 240f, 25))
        assertEquals(24, temperatureIndexAt(300f, 240f, 25))
        assertEquals(0, temperatureIndexAt(50f, 0f, 25))
        assertEquals(0, temperatureIndexAt(50f, 240f, 0))
        assertEquals(0, temperatureIndexAt(50f, 240f, 1))
    }

    @Test
    fun dailyForecastUsesCityTimezoneAndDoesNotInventMissingSamples() {
        val zone = java.time.ZoneId.of("Asia/Shanghai")
        val start = java.time.LocalDate.of(2026, 12, 31).atStartOfDay(zone).toInstant().toEpochMilli()
        val city = com.example.weather_app.model.CityRef("openmeteo", "1", "杭州", latitude = 30.0, longitude = 120.0, timezone = zone.id)
        val snapshot = com.example.weather_app.model.WeatherSnapshot(
            snapshotId = "test", city = city, fetchedAt = start, currentExpiresAt = start, forecastExpiresAt = start,
            hourly = listOf(
                com.example.weather_app.model.HourlyDetail(start - 3_600_000L, 5.0),
                com.example.weather_app.model.HourlyDetail(start, 8.0),
                com.example.weather_app.model.HourlyDetail(start + 3_600_000L, null),
                com.example.weather_app.model.HourlyDetail(start + 23 * 3_600_000L, 10.0),
                com.example.weather_app.model.HourlyDetail(start + 24 * 3_600_000L, 9.0),
            ),
        )
        val hours = dailyHourlyForecast(snapshot, "2026-12-31")
        assertEquals(listOf(start, start + 23 * 3_600_000L), hours.map { it.timeMillis })
        assertEquals(listOf(8, 10), hours.map { it.temperature })
    }

    @Test
    fun adviceUsesRepositoryRuleSourceAndRealWeatherInput() = kotlinx.coroutines.runBlocking {
        val input = com.example.weather_app.model.AdviceInput(
            cityId = "test", snapshotId = "test", source = "open-meteo", observedAt = 1L,
            weather = com.example.weather_app.model.AdviceWeather(temperatureC = 34.0, condition = "阵雨", humidityPercent = 85.0),
        )
        val repository = com.example.weather_app.data.repo.RuleBasedAdviceRepository()
        val result = repository.getAdvice(input) as com.example.weather_app.core.AppResult.Success
        assertEquals(com.example.weather_app.model.AdviceSource.RULE, result.value.source)
        assertTrue(result.value.travel.text.contains("带伞"))
        val cool = repository.getAdvice(input.copy(weather = input.weather.copy(temperatureC = 3.0, condition = "晴"))) as com.example.weather_app.core.AppResult.Success
        assertTrue(cool.value.clothing.text.contains("保暖"))
        assertTrue(result.value.clothing.text != cool.value.clothing.text)
    }

    @Test
    fun forecastKeepsOnlyValidNativeSamplesWithin24HoursAcrossMidnight() {
        val zone = java.time.ZoneId.of("Asia/Shanghai")
        val start = java.time.LocalDateTime.of(2026, 12, 9, 23, 35).atZone(zone).toInstant().toEpochMilli()
        val hour = 3_600_000L
        val snapshot = WeatherSnapshot(
            snapshotId = "boundary", fetchedAt = start, currentExpiresAt = start, forecastExpiresAt = start,
            city = CityRef("openmeteo", "1", "长沙", latitude = 28.2, longitude = 112.97, timezone = zone.id),
            hourly = listOf(
                HourlyDetail(start + 25 * hour, 8.0),
                HourlyDetail(start + 24 * hour, 9.0),
                HourlyDetail(start + hour, 10.0),
                HourlyDetail(start + hour, 99.0),
                HourlyDetail(start, 12.0),
                HourlyDetail(start - hour, 13.0),
                HourlyDetail(start + 2 * hour, null),
                HourlyDetail(start + 3 * hour, Double.NaN),
            ),
        )
        val forecast = snapshot.nextHourlyForecast()
        assertEquals(listOf(start, start + hour, start + 24 * hour), forecast.map { it.timeMillis })
        assertEquals(listOf(12.0, 10.0, 9.0), forecast.map { it.temperatureC })
        assertEquals(java.time.LocalDate.of(2026, 12, 10),
            java.time.Instant.ofEpochMilli(forecast.last().timeMillis).atZone(zone).toLocalDate())
    }
}
