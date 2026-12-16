package com.example.weather_app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.weather_app.core.AppResult
import com.example.weather_app.data.repo.BackendAdviceRepository
import com.example.weather_app.model.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** 实际运行 Android 的 JSON、HTTP 序列化与来源校验；上游为明确标识的测试响应。 */
@RunWith(AndroidJUnit4::class)
class BackendAdviceHttpTest {
    /** 显式开启才调用真实模型（会消耗配额），测试天气不冒充实时观测。 */
    @Test
    fun liveDeepSeekThroughLocalProxy() = runBlocking {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("liveAdvice") == "true")
        val repository = BackendAdviceRepository(BuildConfig.ADVICE_API_URL)
        val input = AdviceInput("verification-synthetic", "android-live-verification", "synthetic-test",
            System.currentTimeMillis(), AdviceWeather(temperatureC = 12.0, feelsLikeC = 9.0,
                condition = "阵雨", humidityPercent = 85.0, windSpeedMps = 4.0,
                precipitationProbabilityPercent = 80.0, next24hMinC = 8.0, next24hMaxC = 15.0,
                sunshineHours = 2.0, uvIndex = 2.0), AdviceScene.COMMUTE)
        val result = (repository.getAdvice(input) as AppResult.Success).value
        assertEquals("Expected a real AI response, not rule fallback", AdviceSource.AI, result.source)
        assertEquals(input.snapshotId, result.snapshotId)
        assertTrue(result.travel.text.isNotBlank())
    }

    @Test
    fun liveWeatherThenDeepSeek() = runBlocking {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("liveWeatherAdvice") == "true")
        val city = CityRef("openmeteo", "1808926", "杭州", latitude = 30.29, longitude = 120.16, timezone = "Asia/Shanghai")
        val weather = com.example.weather_app.data.remote.OpenMeteoGateway().fetch(city, 5, 24)
        assertTrue("Real weather request failed: $weather", weather is AppResult.Success)
        val fetched = (weather as AppResult.Success).value
        val current = requireNotNull(fetched.current)
        val daily = fetched.daily.firstOrNull()
        val input = AdviceInput(city.id, "device-real-weather-${current.observedAt}", "open-meteo", current.observedAt,
            AdviceWeather(temperatureC = current.temperatureC, feelsLikeC = current.feelsLikeC,
                condition = current.conditionText, humidityPercent = current.humidityPercent,
                windSpeedMps = current.windSpeedMps, sunshineHours = daily?.sunshineHours, uvIndex = daily?.uvIndex))
        val result = (BackendAdviceRepository(BuildConfig.ADVICE_API_URL).getAdvice(input) as AppResult.Success).value
        assertEquals("Real weather must produce AI advice", AdviceSource.AI, result.source)
    }

    @Test
    fun postsWeatherWhitelistAndParsesAiReplyOverHttp() = runBlocking {
        val executor = Executors.newSingleThreadExecutor()
        ServerSocket(0).use { server ->
            server.soTimeout = 10_000
            val received = executor.submit<JSONObject> {
                server.accept().use { socket ->
                    socket.soTimeout = 10_000
                    val reader = socket.getInputStream().bufferedReader(Charsets.UTF_8)
                    assertEquals("POST /api/v1/advice HTTP/1.1", reader.readLine())
                    var length = 0
                    while (true) {
                        val line = reader.readLine() ?: error("missing header")
                        if (line.isEmpty()) break
                        if (line.startsWith("Content-Length:", true)) length = line.substringAfter(':').trim().toInt()
                    }
                    val body = CharArray(length)
                    var offset = 0
                    while (offset < length) {
                        val count = reader.read(body, offset, length - offset)
                        check(count > 0)
                        offset += count
                    }
                    val request = JSONObject(String(body))
                    val response = JSONObject().put("snapshotId", "test-snapshot").put("generatedAt", System.currentTimeMillis())
                        .put("source", "AI")
                    listOf("clothing", "travel", "outdoor", "temperatureChange").forEach {
                        response.put(it, JSONObject().put("text", "测试响应：带伞出行。"))
                    }
                    val bytes = response.toString().toByteArray(Charsets.UTF_8)
                    val output = socket.getOutputStream()
                    output.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    output.write(bytes)
                    output.flush()
                    request
                }
            }
            try {
                val repository = BackendAdviceRepository("http://127.0.0.1:${server.localPort}/api/v1/advice")
                val input = AdviceInput("test-city", "test-snapshot", "open-meteo", 1000L,
                    AdviceWeather(temperatureC = 30.0, condition = "rain", sunshineHours = 4.5, uvIndex = 6.0), AdviceScene.OUTDOOR)
                val result = (repository.getAdvice(input) as AppResult.Success).value
                assertEquals(AdviceSource.AI, result.source)
                val payload = received.get(10, TimeUnit.SECONDS)
                assertEquals("OUTDOOR", payload.getString("scene"))
                assertEquals(4.5, payload.getJSONObject("weather").getDouble("sunshineHours"), 0.001)
                assertTrue(payload.getJSONObject("weather").isNull("humidityPercent"))
                assertFalse(payload.has("apiKey"))
            } finally { executor.shutdownNow() }
        }
    }
}
