package com.example.weather_app

import androidx.test.platform.app.InstrumentationRegistry
import com.example.weather_app.core.getOrThrow
import com.example.weather_app.data.local.SQLiteLocalStore
import com.example.weather_app.data.remote.OpenMeteoGateway
import com.example.weather_app.data.repo.WeatherRepository
import com.example.weather_app.model.CityRef
import java.net.InetAddress
import java.net.ServerSocket
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WeatherExtrasHttpTest {
    private val city = CityRef("openmeteo", "123", "杭州", latitude = 30.29, longitude = 120.16, timezone = "Asia/Shanghai")
    private val forecastBody = """
        {"timezone":"Asia/Shanghai","current":{"time":1797700500,"temperature_2m":18,"visibility":3500},
         "daily":{"time":[1797696000,1797782400],"sunrise":[1797720658,null],"sunset":[1797757366,null]}}
    """.trimIndent()

    @Test fun supplementalFieldsKeepUnitsAndSurviveSqliteReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "extras-${UUID.randomUUID()}.db"
        val clock = 1797700500000L
        try {
            TestReply(forecastBody).use { forecast ->
                TestReply("""{"current":{"time":1797699600,"us_aqi":66,"pm2_5":21.7}}""").use { air ->
                    SQLiteLocalStore(context, name).use { store ->
                        store.insertCity(city, 0).getOrThrow()
                        WeatherRepository(OpenMeteoGateway(forecastUrl = forecast.url, airUrl = air.url), store) { clock }
                            .loadWeather(city).getOrThrow()
                    }
                    assertTrue(forecast.request().contains("visibility"))
                    assertTrue(forecast.request().contains("sunrise%2Csunset"))
                    assertTrue(air.request().contains("us_aqi%2Cpm2_5"))
                }
            }
            SQLiteLocalStore(context, name).use { store ->
                val saved = requireNotNull(store.readCache(city.id, clock).getOrThrow()).snapshot
                assertEquals(3500.0, saved.current!!.visibilityMeters!!, 0.0)
                assertEquals("2026-12-20", saved.daily.first().date)
                assertEquals(1797720658000L, saved.daily.first().sunriseMillis)
                assertEquals(1797757366000L, saved.daily.first().sunsetMillis)
                assertNull(saved.daily.last().sunriseMillis)
                assertEquals(66.0, saved.airQuality!!.usAqi!!, 0.0)
                assertEquals(21.7, saved.airQuality!!.pm25!!, 0.0)
                assertEquals(1797699600000L, saved.airQuality!!.observedAt)
            }
        } finally { context.deleteDatabase(name) }
        Unit
    }

    @Test fun airServiceFailureDoesNotBreakWeather() = runBlocking {
        TestReply(forecastBody.replace("\"visibility\":3500", "\"visibility\":-1")).use { forecast ->
            TestReply("{}", "503 Service Unavailable").use { air ->
                val weather = OpenMeteoGateway(forecastUrl = forecast.url, airUrl = air.url).fetch(city).getOrThrow()
                assertEquals(18.0, weather.current!!.temperatureC!!, 0.0)
                assertNull(weather.current!!.visibilityMeters)
                assertNull(weather.airQuality)
            }
        }
    }

    private class TestReply(body: String, status: String = "200 OK") : AutoCloseable {
        private val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 10_000 }
        private val executor = Executors.newSingleThreadExecutor()
        val url = "http://127.0.0.1:${server.localPort}/fixture"
        private val request = executor.submit<String> {
            server.accept().use { socket ->
                socket.soTimeout = 10_000
                val reader = socket.getInputStream().bufferedReader()
                val first = reader.readLine()
                while (!reader.readLine().isNullOrEmpty()) Unit
                val bytes = body.toByteArray()
                socket.getOutputStream().apply {
                    write("HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    write(bytes)
                    flush()
                }
                first
            }
        }
        fun request(): String = request.get(10, TimeUnit.SECONDS)
        override fun close() { server.close(); executor.shutdownNow() }
    }
}
