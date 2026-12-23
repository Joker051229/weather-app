package com.example.weather_app.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.weather_app.core.AppResult
import com.example.weather_app.core.map
import com.example.weather_app.model.*
import com.example.weather_app.ui.common.Ink
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 智能生活建议：本功能的页面、处理和数据实现集中在本文件。
 * 讲解顺序：rememberLifeAdvice() → loadLifeAdvice() → BackendAdviceRepository → requestAdvice() → TravelAdviceCard()。
 * 公共数据结构在 model/，页面切换在 ui/WeatherApp.kt；服务端仍独立运行。
 */

// ========================================================================
// 1. 建议入口、状态与天气输入组装
// ========================================================================

/**
 * 生活建议的页面状态：保存一组综合建议、加载状态和重试次数。
 * 使用 Compose 状态后，数据发生变化时，订阅这些字段的建议卡片会自动刷新。
 */
internal class LifeAdviceState {
    var advice by mutableStateOf<AdviceBundle?>(null)
        internal set
    var loading by mutableStateOf(false)
        internal set
    internal var requestVersion by mutableStateOf(0)
        private set

    fun retry() { requestVersion++ }
}

/**
 * 建议请求入口：天气快照或重试次数改变，就请求一组综合建议，在首页展示四类内容。
 * LaunchedEffect 在输入改变时取消旧协程，避免切换城市后旧请求覆盖新城市的建议。
 * 请求本身通过 AdviceRepository 完成，Compose 不直接持有 DeepSeek 密钥。
 */
@Composable
internal fun rememberLifeAdvice(snapshot: WeatherSnapshot?, repository: AdviceRepository): LifeAdviceState {
    val state = remember { LifeAdviceState() }
    LaunchedEffect(snapshot, state.requestVersion, repository) {
        state.advice = null
        state.loading = false
        if (snapshot != null) {
            state.loading = true
            state.advice = loadLifeAdvice(snapshot, repository)
            state.loading = false
        }
    }
    return state
}

/**
 * 只提交一次 GENERAL 综合场景，返回穿衣、出行、户外和温差四项。
 * BackendAdviceRepository 负责缓存；接口失败时返回本地规则建议。
 */
internal suspend fun loadLifeAdvice(snapshot: WeatherSnapshot, repository: AdviceRepository): AdviceBundle? {
    val result = repository.getAdvice(snapshot.toAdviceInput(AdviceScene.GENERAL))
    return (result as? AppResult.Success)?.value
}

/**
 * 从天气快照提取模型需要的事实：实时温度/体感/湿度/风速，加上降水、温差、日照与紫外线。
 * 按城市时区定位“今天”；未知字段继续保留 null，由后端提示模型不要编造数据。
 */
internal fun WeatherSnapshot.toAdviceInput(scene: AdviceScene): AdviceInput {
    val conditions = current
    val today = java.time.Instant.ofEpochMilli(fetchedAt)
        .atZone(java.time.ZoneId.of(city.timezone)).toLocalDate().toString()
    val day = daily.firstOrNull { it.date == today }
    return AdviceInput(
        cityId = city.id, snapshotId = snapshotId, source = source,
        observedAt = conditions?.observedAt ?: fetchedAt,
        scene = scene,
        weather = AdviceWeather(
            temperatureC = conditions?.temperatureC, feelsLikeC = conditions?.feelsLikeC,
            condition = conditions?.conditionText, humidityPercent = conditions?.humidityPercent,
            windSpeedMps = conditions?.windSpeedMps,
            precipitationProbabilityPercent = hourly.firstOrNull { it.timeMillis >= fetchedAt }?.precipitationProbabilityPercent,
            next24hMinC = alignedHourly?.minOfOrNull { it.temperature }?.toDouble(),
            next24hMaxC = alignedHourly?.maxOfOrNull { it.temperature }?.toDouble(),
            sunshineHours = day?.sunshineHours,
            uvIndex = day?.uvIndex,
        ),
    )
}

// ========================================================================
// 2. 首页显示一组综合生活建议
// ========================================================================

/**
 * 智能生活建议卡片：首页只展示一组综合建议，包含穿衣、出行、户外和温差四项。
 * 该组件只负责显示，天气组装和接口调用在 本文件的 LifeAdviceState 与 BackendAdviceRepository 中。
 */
/** 单条建议的展示模型，category 是分类标签，message 是建议正文。 */
data class TravelAdviceTip(val category: String, val message: String)

@Composable
internal fun TravelAdviceCard(
    advice: AdviceBundle?, loading: Boolean,
    onRetry: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE9F3F0)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("智能生活建议", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("生活小贴士", color = Color(0xFF537F72), fontSize = 11.sp,
                    modifier = Modifier.background(Color.White.copy(alpha = .7f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp))
            }
            // 一次请求返回四类建议，直接展示，避免重复的场景分组。
            if (loading) {
                androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Color(0xFF537F72))
                Text("正在结合当前天气生成建议…", color = Ink, fontSize = 14.sp)
            } else if (advice == null) {
                Text("暂未获取建议，请稍后重试。", color = Ink, fontSize = 14.sp)
            } else {
                val tips = with(advice) { listOf(
                    TravelAdviceTip("穿衣", clothing.text), TravelAdviceTip("出行", travel.text),
                    TravelAdviceTip("户外", outdoor.text), TravelAdviceTip("温差", temperatureChange.text),
                ) }
                tips.forEach { tip ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = .62f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(tip.category, color = Color(0xFF537F72), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.width(42.dp).padding(top = 2.dp))
                        Text(tip.message, color = Ink, fontSize = 13.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
            if (!loading) {
                TextButton(onClick = onRetry) { Text("重新获取", color = Color(0xFF537F72)) }
            }
        }
    }
}

// ========================================================================
// 3. 后端请求、JSON 解析、缓存和失败回退
// ========================================================================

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

// ========================================================================
// 4. 模型不可用时的本地规则建议
// ========================================================================

/**
 * 本地规则降级实现（明确标注 source=RULE）。它不请求任何模型，
 * 只按温度/降水/风速给出保守提示，供 AI 未接入或失败时保底。
 */
class RuleBasedAdviceRepository : AdviceRepository {

    override suspend fun getAdvice(input: AdviceInput): AppResult<AdviceBundle> {
        val weather = input.weather
        val text = buildText(weather, input.scene)
        return AppResult.Success(
            AdviceBundle(
                snapshotId = input.snapshotId,
                generatedAt = System.currentTimeMillis(),
                source = AdviceSource.RULE,
                clothing = AdviceItem(text.first),
                travel = AdviceItem(text.second),
                outdoor = AdviceItem(text.third),
                temperatureChange = AdviceItem(text.fourth),
                disclaimer = "规则生成的保守提示，仅供参考",
            ),
        )
    }

    override suspend fun getClothingAdvice(input: AdviceInput): AppResult<AdviceItem> =
        AppResult.Success(AdviceItem(buildText(input.weather, input.scene).first))

    override suspend fun getTravelAdvice(input: AdviceInput): AppResult<AdviceItem> =
        AppResult.Success(AdviceItem(buildText(input.weather, input.scene).second))

    private fun buildText(weather: AdviceWeather, scene: AdviceScene): Quadruple {
        // 优先使用体感温度决定衣物厚薄；体感缺失时才使用气温。
        val temperature = weather.feelsLikeC ?: weather.temperatureC
        val clothing = when {
            temperature == null -> "温度数据暂缺，出门前请自行判断穿衣厚薄。"
            temperature <= 5 -> "气温很低，建议厚羽绒服并做好手部保暖。"
            temperature <= 12 -> "气温偏低，建议加穿外套或毛衣。"
            temperature <= 20 -> "温度适中，长袖加薄外套即可。"
            temperature <= 28 -> "体感舒适，单层轻便衣物足够。"
            else -> "天气炎热，穿轻薄透气衣物并注意补水。"
        }

        // 出行建议依次判断雷雨、降水和大风；场景为通勤时附加通勤提醒。
        val rainLikelihood = weather.precipitationProbabilityPercent ?: 0.0
        val conditionText = weather.condition ?: ""
        val travel = when {
            conditionText.contains("雷") -> "有雷雨，尽量推迟户外活动，避开大树和空旷高处。"
            rainLikelihood >= 60 || conditionText.contains("雨") || conditionText.contains("雪") ->
                "有降水可能，出门带伞并留意路面湿滑。"
            (weather.windSpeedMps ?: 0.0) >= 10.8 -> "风力较大，骑行与高处活动请谨慎。"
            weather.condition == null && weather.precipitationProbabilityPercent == null -> "降水信息暂缺，出发前请查看最新预报。"
            else -> "可按计划出行，出发前留意最新预报。"
        } + if (scene == AdviceScene.COMMUTE) " 通勤预留余量，注意道路状况。" else ""

        val outdoor = when {
            conditionText.contains("雷") || conditionText.contains("雨") || conditionText.contains("雪") -> "有降水天气，优先安排室内活动。"
            (weather.humidityPercent ?: 50.0) >= 85 && (temperature ?: 20.0) >= 26 ->
                "闷热潮湿，户外活动建议缩短时长并及时补水。"
            rainLikelihood >= 60 -> "降水概率偏高，优先安排室内活动。"
            temperature == null -> "温度信息暂缺，活动前请确认天气并按自身情况安排强度。"
            else -> "户外活动注意按体感增减衣物，及时补水。"
        } + when {
            (weather.uvIndex ?: 0.0) >= 6 -> " 紫外线较强，使用遮阳与防晒措施。"
            weather.sunshineHours != null && weather.sunshineHours >= 6 -> " 日照时间较长，留意遮阳。"
            else -> ""
        }

        // 温差提示只使用真实提供的最低/最高温；数据缺失时说明未知。
        val delta = if (weather.next24hMinC != null && weather.next24hMaxC != null) {
            weather.next24hMaxC - weather.next24hMinC
        } else {
            null
        }
        val temperatureChange = when {
            delta == null -> "未来 24 小时温度变化数据暂缺。"
            delta >= 10 -> "未来 24 小时温差较大（约 ${delta.toInt()}℃），注意早晚增减衣物。"
            else -> "未来 24 小时温度较为平稳。"
        }

        return Quadruple(clothing, travel, outdoor, temperatureChange)
    }

    private data class Quadruple(val first: String, val second: String, val third: String, val fourth: String)
}

// ========================================================================
// 5. 建议接口
// ========================================================================

/**
 * ============================================================================
 * 队友接口 2：大模型智能生活建议（需求 6.6 API-020—022，FR-019—021）
 * ============================================================================
 * 责任人：大模型智能生活建议模块（后端代理 + 客户端 Repository）。
 *
 * 实现要求：
 * - 只消费校验后的天气快照字段（[AdviceInput] 白名单），不得新增天气事实；
 * - 相同 snapshotId 30 分钟内复用结果；
 * - 代理不可达时返回 source=RULE 的本地降级内容，绝不把 rule 标成 ai；
 * - 每类文本 ≤120 字，总文本 ≤600 字，超限按 InvalidPayload 处理。
 */
interface AdviceRepository {
    suspend fun getAdvice(input: AdviceInput): AppResult<AdviceBundle>

    suspend fun getClothingAdvice(input: AdviceInput): AppResult<AdviceItem>

    suspend fun getTravelAdvice(input: AdviceInput): AppResult<AdviceItem>
}
