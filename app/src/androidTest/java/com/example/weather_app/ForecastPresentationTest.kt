package com.example.weather_app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.weather_app.data.repo.WeatherLoad
import com.example.weather_app.model.*
import com.example.weather_app.ui.HomeViewData
import com.example.weather_app.ui.forecast.DailyForecast
import com.example.weather_app.ui.forecast.TemperatureTrendChart
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ForecastPresentationTest {
    @get:Rule val compose = createComposeRule()
    private val start = Instant.parse("2026-12-23T03:00:00Z").toEpochMilli()

    @Test
    fun dailyColumnsKeepTheirDetailNavigation() {
        val snapshot = WeatherSnapshot(
            "test", CityRef("openmeteo", "1", "长沙", latitude = 28.2, longitude = 112.97, timezone = "Asia/Shanghai"),
            daily = listOf(
                DailyForecast("2026-12-23", 4.0, 8.0, conditionText = "阴"),
                DailyForecast("2026-12-24", null, 7.0, conditionText = "小雨"),
            ), fetchedAt = start, currentExpiresAt = start, forecastExpiresAt = start,
        )
        val home = HomeViewData.from(snapshot, WeatherLoad(snapshot, Freshness.FRESH, 0, false))
        var opened: DaySummary? = null
        compose.setContent { MaterialTheme { DailyForecast(home) { opened = it } } }
        compose.onNodeWithText("多日气温走势").assertIsDisplayed()
        compose.onNodeWithContentDescription("明天，2026-12-24，小雨，最高7度，最低暂无度").performClick()
        assertEquals("2026-12-24", opened?.date)
    }

    @Test
    fun hourlyColumnSelectionShowsMatchingWeatherAndTemperature() {
        val points = listOf(HourlyWeather(start, 5), HourlyWeather(start + 3_600_000L, 7))
        val details = listOf(
            HourlyDetail(start, 5.0, "3", 0.0, 2.0),
            HourlyDetail(start + 3_600_000L, 7.0, "80", 60.0, 3.0),
        )
        compose.setContent { MaterialTheme { TemperatureTrendChart(points, timezone = "Asia/Shanghai", details = details) } }
        compose.onNodeWithContentDescription("12月23日 12:00，阵雨，7摄氏度").performClick()
        compose.onNodeWithText("7°C").assertIsDisplayed()
        compose.onNodeWithText("12月23日 12:00").assertIsDisplayed()
    }
}
