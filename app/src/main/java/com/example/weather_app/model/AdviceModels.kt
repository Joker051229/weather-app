package com.example.weather_app.model

/** 生活建议数据契约：AdviceWeather 是天气输入，AdviceInput 包含城市和快照标识，AdviceBundle 是四类建议输出。
 * AdviceSource 区分大模型结果 AI 和本地规则结果 RULE，便于排查实际数据来源。 */
enum class AdviceScene { COMMUTE, OUTDOOR, GENERAL }

data class AdviceWeather(
    val temperatureC: Double? = null,
    val feelsLikeC: Double? = null,
    val condition: String? = null,
    val humidityPercent: Double? = null,
    val windSpeedMps: Double? = null,
    val precipitationProbabilityPercent: Double? = null,
    val next24hMinC: Double? = null,
    val next24hMaxC: Double? = null,
    val sunshineHours: Double? = null,
    val uvIndex: Double? = null,
)

data class AdviceInput(
    val cityId: String,
    val snapshotId: String,
    val source: String,
    val observedAt: Long,
    val weather: AdviceWeather,
    val scene: AdviceScene = AdviceScene.GENERAL,
)

data class AdviceItem(val text: String)

enum class AdviceSource { AI, RULE }

data class AdviceBundle(
    val snapshotId: String,
    val generatedAt: Long,
    val source: AdviceSource,
    val clothing: AdviceItem,
    val travel: AdviceItem,
    val outdoor: AdviceItem,
    val temperatureChange: AdviceItem,
    val disclaimer: String = "AI 生成的日常生活建议，仅供参考",
)
