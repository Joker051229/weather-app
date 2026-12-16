package com.example.weather_app.data.repo

import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import com.example.weather_app.model.AdviceBundle
import com.example.weather_app.model.AdviceInput
import com.example.weather_app.model.AdviceItem
import com.example.weather_app.model.AdviceScene
import com.example.weather_app.model.AdviceSource
import com.example.weather_app.model.AdviceWeather
import com.example.weather_app.model.ImagePage
import com.example.weather_app.model.ImageResource
import com.example.weather_app.model.UploadImage
import com.example.weather_app.model.CityRef

/**
 * ============================================================================
 * 队友接口 1：服务器图片共享（需求 6.5 API-017—019，FR-014—016）
 * ============================================================================
 * 责任人：服务器端与实景图片共享模块。
 *
 * 实现要求：
 * - 按 6.5 的 HTTP 契约实现本接口（multipart 上传 + 幂等键、同城分页、详情）；
 * - 只消费 [CityRef]，不维护天气数据；
 * - 401 映射 Auth、413 映射 Unavailable(caption 提示改为「图片过大」)、429 映射 RateLimited；
 * - 图片展示库（如 Coil）版本需与现有 Compose 版本一起核验后再引入。
 *
 * 交付后只需把 [UnconfiguredImageRepository] 换成实现类，UI 无需改动。
 */
interface ImageRepository {
    suspend fun uploadImage(city: CityRef, image: UploadImage, idempotencyKey: String): AppResult<ImageResource>

    suspend fun listImages(cityId: String, cursor: String? = null, limit: Int = 20): AppResult<ImagePage>

    suspend fun getImageDetail(imageId: String): AppResult<ImageResource>
}

/** 占位实现：能力未接入时所有调用返回 Unavailable，UI 显示「图片共享功能待接入」。 */
class UnconfiguredImageRepository : ImageRepository {
    override suspend fun uploadImage(city: CityRef, image: UploadImage, idempotencyKey: String): AppResult<ImageResource> =
        AppResult.Failure(AppError.Unavailable, "图片服务器尚未配置")

    override suspend fun listImages(cityId: String, cursor: String?, limit: Int): AppResult<ImagePage> =
        AppResult.Failure(AppError.Unavailable, "图片服务器尚未配置")

    override suspend fun getImageDetail(imageId: String): AppResult<ImageResource> =
        AppResult.Failure(AppError.Unavailable, "图片服务器尚未配置")
}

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
        val temperature = weather.feelsLikeC ?: weather.temperatureC
        val clothing = when {
            temperature == null -> "温度数据暂缺，出门前请自行判断穿衣厚薄。"
            temperature <= 5 -> "气温很低，建议厚羽绒服并做好手部保暖。"
            temperature <= 12 -> "气温偏低，建议加穿外套或毛衣。"
            temperature <= 20 -> "温度适中，长袖加薄外套即可。"
            temperature <= 28 -> "体感舒适，单层轻便衣物足够。"
            else -> "天气炎热，穿轻薄透气衣物并注意补水。"
        }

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

/** 由 [AdviceScene] 与快照拼装请求；实现方可按需扩展字段，但白名单之外不得新增。 */
fun AdviceInput.copyWithScene(scene: AdviceScene): AdviceInput = copy(scene = scene)
