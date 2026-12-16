package com.example.weather_app

import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import com.example.weather_app.data.repo.WeatherAlertRepository
import com.example.weather_app.model.CityRef
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class WeatherAlertRepositoryTest {
    private val city = CityRef("openmeteo", "1815577", "长沙", "湖南", "CN", 28.2, 112.9, "Asia/Shanghai")

    @Test
    fun subscriptionPostsOnlyRecipientAndCityToServer() { runBlocking {
        val executor = Executors.newSingleThreadExecutor()
        ServerSocket(0).use { server ->
            val request = executor.submit<String> {
                server.accept().use { socket ->
                    val reader = java.io.DataInputStream(socket.getInputStream())
                    assertEquals("POST /api/v1/alerts/subscriptions HTTP/1.1", reader.readLine())
                    var length = 0
                    while (true) {
                        val line = reader.readLine() ?: error("missing headers")
                        if (line.isEmpty()) break
                        if (line.startsWith("Content-Length:", true)) length = line.substringAfter(':').trim().toInt()
                    }
                    val body = ByteArray(length)
                    reader.readFully(body)
                    socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 15\r\nConnection: close\r\n\r\n{\"enabled\":true}".toByteArray())
                    String(body, Charsets.UTF_8)
                }
            }
            val result = WeatherAlertRepository("http://127.0.0.1:${server.localPort}/api/v1/advice")
                .setSubscription("person@qq.com", city, true)
            assertTrue("Unexpected alert result: $result", result is AppResult.Success)
            val payload = JSONObject(request.get(5, TimeUnit.SECONDS))
            assertEquals("person@qq.com", payload.getString("email"))
            assertEquals(city.id, payload.getJSONObject("city").getString("id"))
            assertEquals(city.latitude, payload.getJSONObject("city").getDouble("latitude"), 0.0)
            assertTrue(payload.toString().contains("person@qq.com"))
        }
        executor.shutdownNow()
    } }

    @Test
    fun unconfiguredSmtpIsReportedWithoutEnablingAlerts() { runBlocking {
        ServerSocket(0).use { server ->
            val executor = Executors.newSingleThreadExecutor()
            val peer = executor.submit {
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    while (!reader.readLine().isNullOrEmpty()) { }
                    val body = "{\"error\":\"SMTP_NOT_CONFIGURED\"}"
                    socket.getOutputStream().write("HTTP/1.1 503 Service Unavailable\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".toByteArray())
                }
            }
            val result = WeatherAlertRepository("http://127.0.0.1:${server.localPort}/api/v1/advice")
                .setSubscription("person@qq.com", city, true)
            assertEquals(AppError.Unavailable, (result as? AppResult.Failure)?.error)
            peer.get(5, TimeUnit.SECONDS)
            executor.shutdownNow()
        }
    } }
}
