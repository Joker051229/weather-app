package com.example.weather_app

import com.example.weather_app.data.repo.BackendAdviceRepository
import com.example.weather_app.model.*
import com.example.weather_app.ui.advice.loadLifeAdvice
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AllLifeAdviceTest {
    private val now = 1_800_000L
    private val snapshot = WeatherSnapshot(
        snapshotId = "warm", fetchedAt = now, currentExpiresAt = now, forecastExpiresAt = now,
        city = CityRef("openmeteo", "1", "长沙", latitude = 28.2, longitude = 112.97, timezone = "Asia/Shanghai"),
        current = CurrentConditions(temperatureC = 34.0, conditionText = "晴", observedAt = now),
    )

    @Test
    fun requestsOneGeneralAdviceAndRefreshesWhenWeatherChanges() = runBlocking {
        val requests = mutableListOf<AdviceInput>()
        val repository = BackendAdviceRepository("unused", clock = { now }, request = { input ->
            requests += input
            val text = "${input.scene}:${input.weather.temperatureC}:${input.weather.condition}"
            AdviceBundle(input.snapshotId, now, AdviceSource.AI,
                AdviceItem("穿衣$text"), AdviceItem("出行$text"), AdviceItem("户外$text"), AdviceItem("温差$text"))
        })
        val warm = requireNotNull(loadLifeAdvice(snapshot, repository))
        assertEquals(listOf(AdviceScene.GENERAL), requests.map { it.scene })
        assertEquals("warm", warm.snapshotId)
        assertTrue(warm.travel.text.contains("34.0:晴"))

        val coldSnapshot = snapshot.copy(snapshotId = "cold", current = snapshot.current!!.copy(temperatureC = 3.0, conditionText = "阵雨"))
        val cold = requireNotNull(loadLifeAdvice(coldSnapshot, repository))
        assertEquals(2, requests.size)
        assertTrue(requests.all { it.scene == AdviceScene.GENERAL })
        assertEquals("cold", cold.snapshotId)
        assertTrue(cold.travel.text.contains("3.0:阵雨"))
        assertNotEquals(warm, cold)
    }

    @Test
    fun modelFailureProvidesGeneralAdviceAndRespondsToChangedWeather() = runBlocking {
        val repository = BackendAdviceRepository("unused", request = { throw IOException("offline") })
        val warm = requireNotNull(loadLifeAdvice(snapshot, repository))
        assertEquals(AdviceSource.RULE, warm.source)
        val cold = requireNotNull(loadLifeAdvice(snapshot.copy(snapshotId = "cold",
            current = snapshot.current!!.copy(temperatureC = 3.0, conditionText = "阵雨")), repository))
        assertEquals(AdviceSource.RULE, cold.source)
        assertTrue(cold.travel.text.contains("带伞") && cold.clothing.text.contains("保暖"))
        assertNotEquals(warm.clothing.text, cold.clothing.text)
    }
}
