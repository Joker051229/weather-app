package com.example.weather_app

import com.example.weather_app.core.AppResult
import com.example.weather_app.data.repo.BackendAdviceRepository
import com.example.weather_app.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class BackendAdviceRepositoryTest {
    private val input = AdviceInput("city", "snapshot", "open-meteo", 1000L,
        AdviceWeather(temperatureC = 34.0, feelsLikeC = 38.0, condition = "阵雨", humidityPercent = 85.0))
    private fun bundle(input: AdviceInput, time: Long) = AdviceBundle(
        input.snapshotId, time, AdviceSource.AI, AdviceItem("轻薄透气衣物"), AdviceItem("带伞慢行"),
        AdviceItem("减少剧烈户外运动"), AdviceItem("早晚注意增减衣物"),
    )

    @Test
    fun cacheIsSharedByCategoryAndKeyedBySceneAndWeatherWithThirtyMinuteExpiry() = runBlocking {
        var now = 1000L
        var calls = 0
        val repository = BackendAdviceRepository("unused", clock = { now }, request = { calls++; bundle(it, now) })
        (1..3).map { async { repository.getAdvice(input) } }.awaitAll()
        repository.getClothingAdvice(input)
        repository.getTravelAdvice(input)
        assertEquals(1, calls)
        repository.getAdvice(input.copy(scene = AdviceScene.COMMUTE))
        repository.getAdvice(input.copy(weather = input.weather.copy(temperatureC = 5.0)))
        assertEquals(3, calls)
        now += 30 * 60 * 1000
        repository.getAdvice(input)
        assertEquals(4, calls)
    }

    @Test
    fun invalidReplyAndNetworkFailureFallBackToRulesButRetryCanRecover() = runBlocking {
        var calls = 0
        val repository = BackendAdviceRepository("unused", clock = { 1000L }, request = {
            calls++
            when (calls) {
                1 -> throw IOException("unavailable")
                2 -> bundle(it, 1000L).copy(snapshotId = "different-city")
                3 -> bundle(it, 1000L).copy(clothing = AdviceItem("长".repeat(121)))
                else -> bundle(it, 1000L)
            }
        })
        repeat(3) {
            val fallback = (repository.getAdvice(input) as AppResult.Success).value
            assertEquals(AdviceSource.RULE, fallback.source)
            assertTrue(fallback.travel.text.contains("带伞"))
        }
        assertEquals(AdviceSource.AI, (repository.getAdvice(input) as AppResult.Success).value.source)
        assertEquals(4, calls)
    }

    @Test
    fun cancellationPropagatesInsteadOfPublishingStaleRules() = runBlocking {
        val repository = BackendAdviceRepository("unused", request = { throw CancellationException("city changed") })
        try {
            repository.getAdvice(input)
            fail("cancellation must propagate")
        } catch (_: CancellationException) { }
    }
}
