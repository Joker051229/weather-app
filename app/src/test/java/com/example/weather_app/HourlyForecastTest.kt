package com.example.weather_app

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
    fun forecastCoversFull24HoursAcrossMidnight() {
        val start = java.util.GregorianCalendar(2026, 11, 9, 23, 35).timeInMillis
        val forecast = demoHourlyForecast(start, 26)

        assertEquals(25, forecast.size)
        assertEquals(start, forecast.first().timeMillis)
        assertEquals(start + 24 * 3_600_000L, forecast.last().timeMillis)
        assertEquals(26, forecast.first().temperature)
        assertTrue(forecast.zipWithNext().all { (a, b) -> b.timeMillis - a.timeMillis == 3_600_000L })
        assertEquals("12月10日 00:35", forecast[1].dateTime)
        assertEquals("12月10日 23:35", forecast.last().dateTime)
    }
}

