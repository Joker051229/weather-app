package com.example.weather_app.ui.advice

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.weather_app.core.AppResult
import com.example.weather_app.data.repo.AdviceRepository
import com.example.weather_app.model.AdviceBundle
import com.example.weather_app.model.AdviceInput
import com.example.weather_app.model.AdviceScene
import com.example.weather_app.model.AdviceWeather
import com.example.weather_app.model.WeatherSnapshot

/**
 * 生活建议的页面状态：保存建议、当前场景、加载状态和重试次数。
 * 使用 Compose 状态后，数据发生变化时，订阅这些字段的建议卡片会自动刷新。
 */
internal class LifeAdviceState {
    var advice by mutableStateOf<AdviceBundle?>(null)
        internal set
    var scene by mutableStateOf(AdviceScene.GENERAL)
    var loading by mutableStateOf(false)
        internal set
    internal var requestVersion by mutableStateOf(0)
        private set

    fun retry() { requestVersion++ }
}

/**
 * 建议请求入口：天气快照、场景或重试次数任一改变，就重新整理天气并请求建议。
 * LaunchedEffect 在输入改变时取消旧协程，避免切换城市后旧请求覆盖新城市的建议。
 * 请求本身通过 AdviceRepository 完成，Compose 不直接持有 DeepSeek 密钥。
 */
@Composable
internal fun rememberLifeAdvice(snapshot: WeatherSnapshot?, repository: AdviceRepository): LifeAdviceState {
    val state = remember { LifeAdviceState() }
    LaunchedEffect(snapshot, state.scene, state.requestVersion, repository) {
        state.advice = null
        state.loading = false
        if (snapshot != null) {
            state.loading = true
            val result = repository.getAdvice(snapshot.toAdviceInput(state.scene))
            state.advice = (result as? AppResult.Success)?.value
            state.loading = false
        }
    }
    return state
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
