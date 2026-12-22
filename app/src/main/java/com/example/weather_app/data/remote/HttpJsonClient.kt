package com.example.weather_app.data.remote

import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.net.URLEncoder

/**
 * 极简 HTTPS GET + JSON 客户端：只用 JDK 自带 HttpURLConnection 与 Android 自带 org.json，
 * 不引入新依赖，保证既有 AGP/Kotlin/Compose 版本可直接编译。
 * 若后续要换 Retrofit/OkHttp，只需替换本类实现，上层网关与 Repository 不变。
 *
 * 超时口径对齐需求 5.4：连接 10s、整体 15s。
 */
class HttpJsonClient(
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 15_000,
) {

    /** 将查询参数拼接成 URL → GET 请求 → 检查 HTTP 状态码 → 解析 JSONObject。 */
    suspend fun getJson(
        baseUrl: String,
        query: Map<String, String?>,
        headers: Map<String, String> = emptyMap(),
    ): AppResult<JSONObject> = withContext(Dispatchers.IO) {
        val url = buildUrl(baseUrl, query)
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                setRequestProperty("Accept", "application/json")
                headers.forEach { (key, value) -> setRequestProperty(key, value) }
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                val body = connection.errorStream?.bufferedReader()?.use { it.readText() }
                return@withContext AppResult.Failure(mapHttpError(status), body?.take(300))
            }
            val text = connection.inputStream.bufferedReader().use { it.readText() }
            if (text.isBlank()) {
                return@withContext AppResult.Failure(AppError.InvalidPayload, "响应为空")
            }
            AppResult.Success(JSONObject(text))
        } catch (timeout: SocketTimeoutException) {
            AppResult.Failure(AppError.Timeout, timeout.message)
        } catch (dns: UnknownHostException) {
            AppResult.Failure(AppError.Network, dns.message)
        } catch (io: IOException) {
            AppResult.Failure(AppError.Network, io.message)
        } catch (parse: org.json.JSONException) {
            AppResult.Failure(AppError.InvalidPayload, parse.message)
        } finally {
            connection?.disconnect()
        }
    }

    private fun buildUrl(baseUrl: String, query: Map<String, String?>): String {
        val filtered = query.filterValues { it != null && it.isNotBlank() }
        if (filtered.isEmpty()) return baseUrl
        val separator = if (baseUrl.contains('?')) '&' else '?'
        val encoded = filtered.entries.joinToString("&") { (key, value) ->
            "$key=${URLEncoder.encode(value!!, "UTF-8")}"
        }
        return "$baseUrl$separator$encoded"
    }

    companion object {
        fun mapHttpError(status: Int): AppError = when (status) {
            400, 422 -> AppError.InvalidInput
            401, 403 -> AppError.Auth
            404 -> AppError.NotFound
            408, 504 -> AppError.Timeout
            429 -> AppError.RateLimited
            in 500..599 -> AppError.Network
            else -> AppError.Network
        }
    }
}
