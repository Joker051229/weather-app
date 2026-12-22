package com.example.weather_app.data.repo

import com.example.weather_app.core.AppResult
import com.example.weather_app.model.AdviceBundle
import com.example.weather_app.model.AdviceInput
import com.example.weather_app.model.AdviceItem
import com.example.weather_app.model.AdviceScene
import com.example.weather_app.model.AdviceSource
import com.example.weather_app.model.AdviceWeather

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
