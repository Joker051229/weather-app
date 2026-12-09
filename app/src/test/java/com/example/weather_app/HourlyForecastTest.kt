package com.example.weather_app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HourlyForecastTest {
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

