package com.example.weather_app

import com.example.weather_app.ui.forecast.forecastTemperatureFraction
import com.example.weather_app.ui.forecast.temperatureIndexAt
import org.junit.Assert.assertEquals
import org.junit.Test

class ForecastChartGeometryTest {
    @Test
    fun temperatureAxisHandlesNegativeAndConstantTemperatures() {
        assertEquals(0f, forecastTemperatureFraction(8.0, -2.0, 8.0), 0f)
        assertEquals(.5f, forecastTemperatureFraction(3.0, -2.0, 8.0), 0f)
        assertEquals(1f, forecastTemperatureFraction(-2.0, -2.0, 8.0), 0f)
        assertEquals(.5f, forecastTemperatureFraction(5.0, 5.0, 5.0), 0f)
    }

    @Test
    fun hourlySelectionMatchesColumnCentersAndClampsAtEdges() {
        val columnWidth = 72f
        val width = 5 * columnWidth
        fun selected(x: Float) = temperatureIndexAt(x - columnWidth / 2, width - columnWidth, 5)
        assertEquals(0, selected(0f))
        assertEquals(0, selected(36f))
        assertEquals(2, selected(180f))
        assertEquals(4, selected(324f))
        assertEquals(4, selected(500f))
    }
}
