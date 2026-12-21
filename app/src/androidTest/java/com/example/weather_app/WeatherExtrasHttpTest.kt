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

    @Test fun citySearchPrefersTheProvincialCapitalOverSameNameTowns() = runBlocking {
        val cityJson = """{"results":[{"id":1815577,"name":"长沙市","feature_code":"PPLA","admin1":"湖南","country_code":"CN","latitude":28.20,"longitude":112.97,"timezone":"Asia/Shanghai"}]}"""
        val townJson = """{"results":[{"id":8400146,"name":"长沙","feature_code":"PPLA4","admin1":"重庆市","admin2":"重庆市","country_code":"CN","latitude":31.00,"longitude":108.30,"timezone":"Asia/Shanghai"}]}"""
        TestReply(townJson, connections = 2, bodyFor = { request ->
            if (request.contains("%E5%B8%82")) cityJson else townJson
        }).use { geo ->
            val places = OpenMeteoGateway(geoUrl = geo.url).searchCityRefs("长沙").getOrThrow()
            assertEquals(listOf("1815577"), places.map { it.providerCityId })
            assertEquals(28.20, places.first().latitude, 0.0)
        }
        TestReply(townJson, connections = 2).use { geo ->
            val places = OpenMeteoGateway(geoUrl = geo.url).searchCityRefs("长沙，重庆市").getOrThrow()
            assertEquals("8400146", places.single().providerCityId)
            assertTrue(places.single().displayLabel.contains("重庆市 · 乡镇级"))
        }
        val romanized = """{"results":[{"id":8400146,"name":"Changsha","feature_code":"PPLA4","admin1":"重庆市","latitude":31.00,"longitude":108.30,"timezone":"Asia/Shanghai"},{"id":1815577,"name":"长沙市","feature_code":"PPLA","admin1":"湖南","latitude":28.20,"longitude":112.97,"timezone":"Asia/Shanghai"}]}"""
        TestReply(romanized).use { geo ->
            val places = OpenMeteoGateway(geoUrl = geo.url).searchCityRefs("Changsha").getOrThrow()
            assertEquals("1815577", places.first().providerCityId)
            assertTrue(geo.request().contains("count=100"))
        }
    }

    private class TestReply(
        body: String,
        status: String = "200 OK",
        connections: Int = 1,
        bodyFor: (String) -> String = { body },
    ) : AutoCloseable {
        private val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 10_000 }
        private val executor = Executors.newSingleThreadExecutor()
        val url = "http://127.0.0.1:${server.localPort}/fixture"
        private val requests = executor.submit<List<String>> {
            List(connections) { server.accept().use { socket ->
                socket.soTimeout = 10_000
                val reader = socket.getInputStream().bufferedReader()
                val first = reader.readLine()
                while (!reader.readLine().isNullOrEmpty()) Unit
                val bytes = bodyFor(first).toByteArray()
                socket.getOutputStream().apply {
                    write("HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    write(bytes)
                    flush()
                }
                first
            } }
        }
        fun request(): String = requests.get(10, TimeUnit.SECONDS).single()
        override fun close() { server.close(); executor.shutdownNow() }
    }
}
