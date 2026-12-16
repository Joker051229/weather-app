package com.example.weather_app.data.repo

import android.util.Patterns
import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import com.example.weather_app.model.CityRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Sends an email/city subscription to the local server; SMTP secrets never enter the app. */
class WeatherAlertRepository(private val adviceEndpoint: String) {
    suspend fun setSubscription(email: String, city: CityRef, enabled: Boolean): AppResult<Unit> =
        withContext(Dispatchers.IO) {
            if (!Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) {
                return@withContext AppResult.Failure(AppError.InvalidInput)
            }
            val connection = try { URL(alertEndpoint(adviceEndpoint)).openConnection() as HttpURLConnection }
            catch (error: Exception) { return@withContext AppResult.Failure(AppError.InvalidInput, error.message) }
            try {
                connection.requestMethod = if (enabled) "POST" else "DELETE"
                connection.connectTimeout = 5_000
                connection.readTimeout = 8_000
                connection.instanceFollowRedirects = false
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.setRequestProperty("Accept", "application/json")
                val cityJson = JSONObject().apply {
                    put("id", city.id); put("name", city.displayLabel)
                    put("latitude", city.latitude); put("longitude", city.longitude)
                    put("timezone", city.timezone)
                }
                val payload = if (enabled) JSONObject().put("email", email.trim()).put("city", cityJson)
                else JSONObject().put("email", email.trim()).put("cityId", city.id)
                connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                if (connection.responseCode in 200..299) AppResult.Success(Unit)
                else AppResult.Failure(
                    when (connection.responseCode) {
                        400 -> AppError.InvalidInput
                        503 -> AppError.Unavailable
                        in 500..599 -> AppError.Network
                        else -> AppError.Unavailable
                    },
                    connection.errorStream?.bufferedReader()?.use { it.readText() }?.let {
                        runCatching { JSONObject(it).optString("error") }.getOrNull()?.takeIf(String::isNotBlank) ?: it
                    }?.take(160),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppResult.Failure(AppError.Network, error.message)
            } finally {
                connection.disconnect()
            }
        }

    private fun alertEndpoint(endpoint: String): String {
        val marker = "/api/v1/advice"
        require(endpoint.endsWith(marker)) { "Unexpected advice endpoint" }
        return endpoint.removeSuffix(marker) + "/api/v1/alerts/subscriptions"
    }
}
