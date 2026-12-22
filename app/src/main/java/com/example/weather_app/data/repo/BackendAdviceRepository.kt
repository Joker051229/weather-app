package com.example.weather_app.data.repo

import com.example.weather_app.core.AppResult
import com.example.weather_app.core.map
import com.example.weather_app.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

/** 供应商密钥仅在代理端；App 发送天气白名单，失败时返回明确标注的规则建议。 */
class BackendAdviceRepository(
    private val endpoint: String,
    private val fallback: AdviceRepository = RuleBasedAdviceRepository(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val request: suspend (AdviceInput) -> AdviceBundle = { input -> requestAdvice(endpoint, input) },
) : AdviceRepository {
    private val mutex = Mutex()
    private val cache = linkedMapOf<AdviceInput, AdviceBundle>()

    // 先查同一组天气与场景的缓存；成功的 AI 结果保留 30 分钟，避免重复请求。
    override suspend fun getAdvice(input: AdviceInput): AppResult<AdviceBundle> = mutex.withLock {
        cache.entries.removeAll { clock() - it.value.generatedAt !in 0 until CACHE_MS }
        cache[input]?.let { return@withLock AppResult.Success(it) }
        try {
            val bundle = request(input)
            coroutineContext.ensureActive()
            // 校验快照标识、生成时间和四类文本，防止接收过期或不完整的建议。
            require(bundle.snapshotId == input.snapshotId && bundle.source == AdviceSource.AI)
            require(clock() - bundle.generatedAt in -60_000L until CACHE_MS)
            require(listOf(bundle.clothing, bundle.travel, bundle.outdoor, bundle.temperatureChange)
                .all { it.text.isNotBlank() && it.text.codePointCount(0, it.text.length) <= 120 })
            if (cache.size >= 32) cache.remove(cache.keys.first())
            cache[input] = bundle
            AppResult.Success(bundle)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            coroutineContext.ensureActive()
            // 规则结果不缓存成 AI；下一次重试仍然尝试代理。
            fallback.getAdvice(input)
        }
    }

    override suspend fun getClothingAdvice(input: AdviceInput): AppResult<AdviceItem> = getAdvice(input).map { it.clothing }
    override suspend fun getTravelAdvice(input: AdviceInput): AppResult<AdviceItem> = getAdvice(input).map { it.travel }

    companion object { private const val CACHE_MS = 30 * 60 * 1000L }
}

/** 客户端请求自建后端，而非直接调用 DeepSeek；网络读写放在 IO 协程中，避免阻塞界面。 */
private suspend fun requestAdvice(endpoint: String, input: AdviceInput): AdviceBundle = withContext(Dispatchers.IO) {
    val url = URL(endpoint)
    require(url.protocol == "https" || (url.protocol == "http" && url.host in setOf("127.0.0.1", "localhost", "10.0.2.2")))
    val connection = url.openConnection() as HttpURLConnection
    try {
        connection.requestMethod = "POST"
        connection.connectTimeout = 5_000
        connection.readTimeout = 30_000
        connection.instanceFollowRedirects = false
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.setRequestProperty("Accept", "application/json")
        // 第一步：把天气事实编码为 JSON；未知数据使用 JSON null，不用 0 冒充。
        val weather = JSONObject().apply {
            val w = input.weather
            put("temperatureC", w.temperatureC ?: JSONObject.NULL)
            put("feelsLikeC", w.feelsLikeC ?: JSONObject.NULL)
            put("condition", w.condition ?: JSONObject.NULL)
            put("humidityPercent", w.humidityPercent ?: JSONObject.NULL)
            put("windSpeedMps", w.windSpeedMps ?: JSONObject.NULL)
            put("precipitationProbabilityPercent", w.precipitationProbabilityPercent ?: JSONObject.NULL)
            put("next24hMinC", w.next24hMinC ?: JSONObject.NULL)
            put("next24hMaxC", w.next24hMaxC ?: JSONObject.NULL)
            put("sunshineHours", w.sunshineHours ?: JSONObject.NULL)
            put("uvIndex", w.uvIndex ?: JSONObject.NULL)
        }
        val payload = JSONObject().put("cityId", input.cityId).put("snapshotId", input.snapshotId)
            .put("source", input.source).put("observedAt", input.observedAt)
            .put("scene", input.scene.name).put("weather", weather).toString()
        // 第二步：POST 到 /api/v1/advice，等待服务器返回 JSON。
        connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
        coroutineContext.ensureActive()
        check(connection.responseCode == 200)
        val body = connection.inputStream.use { stream ->
            val bytes = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(2048)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                check(bytes.size() + count <= 16_384)
                bytes.write(buffer, 0, count)
            }
            JSONObject(bytes.toString("UTF-8"))
        }
        // 第三步：将四类建议解析为 AdviceBundle，界面再按分类展示文本。
        fun item(key: String) = AdviceItem(body.getJSONObject(key).getString("text").trim())
        AdviceBundle(
            snapshotId = body.getString("snapshotId"), generatedAt = body.getLong("generatedAt"),
            source = AdviceSource.valueOf(body.getString("source")), clothing = item("clothing"),
            travel = item("travel"), outdoor = item("outdoor"), temperatureChange = item("temperatureChange"),
            disclaimer = "AI 生成的日常生活建议，仅供参考",
        )
    } finally { connection.disconnect() }
}
