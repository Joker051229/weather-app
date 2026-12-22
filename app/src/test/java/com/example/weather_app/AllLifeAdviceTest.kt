package com.example.weather_app

import com.example.weather_app.data.repo.BackendAdviceRepository
import com.example.weather_app.model.*
import com.example.weather_app.ui.advice.loadAllLifeAdvice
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
    private val scenes = listOf(AdviceScene.GENERAL, AdviceScene.COMMUTE, AdviceScene.OUTDOOR)

    @Test
    fun requestsEverySceneAndRefreshesAllGroupsWhenWeatherChanges() = runBlocking {
        val requests = mutableListOf<AdviceInput>()
        val repository = BackendAdviceRepository("unused", clock = { now }, request = { input ->
            requests += input
            val text = "${input.scene}:${input.weather.temperatureC}:${input.weather.condition}"
            AdviceBundle(input.snapshotId, now, AdviceSource.AI,
                AdviceItem("穿衣$text"), AdviceItem("出行$text"), AdviceItem("户外$text"), AdviceItem("温差$text"))
        })
        val warm = requireNotNull(loadAllLifeAdvice(snapshot, repository))
        assertEquals(scenes, requests.map { it.scene })
        assertEquals(scenes, warm.map { it.scene })
        assertEquals(3, warm.map { it.advice.travel.text }.distinct().size)

        val coldSnapshot = snapshot.copy(snapshotId = "cold", current = snapshot.current!!.copy(temperatureC = 3.0, conditionText = "阵雨"))
        val cold = requireNotNull(loadAllLifeAdvice(coldSnapshot, repository))
        assertEquals(6, requests.size)
        assertEquals(scenes, requests.takeLast(3).map { it.scene })
        assertTrue(cold.all { it.advice.snapshotId == "cold" && it.advice.travel.text.contains("3.0:阵雨") })
        assertTrue(warm.zip(cold).all { (before, after) -> before.advice != after.advice })
    }

    @Test
    fun modelFailureStillProvidesEverySceneAndRespondsToChangedWeather() = runBlocking {
        val repository = BackendAdviceRepository("unused", request = { throw IOException("offline") })
        val warm = requireNotNull(loadAllLifeAdvice(snapshot, repository))
        assertEquals(scenes, warm.map { it.scene })
        assertTrue(warm.all { it.advice.source == AdviceSource.RULE })
        val cold = requireNotNull(loadAllLifeAdvice(snapshot.copy(snapshotId = "cold",
            current = snapshot.current!!.copy(temperatureC = 3.0, conditionText = "阵雨")), repository))
        assertEquals(3, cold.size)
        assertTrue(cold.all { it.advice.travel.text.contains("带伞") && it.advice.clothing.text.contains("保暖") })
        assertTrue(warm.zip(cold).all { (before, after) -> before.advice.clothing.text != after.advice.clothing.text })
    }
}
