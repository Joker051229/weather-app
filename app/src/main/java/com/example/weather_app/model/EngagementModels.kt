package com.example.weather_app.model

/**
 * 队友模块共用的对接模型（图片共享 / 大模型建议 / 出行窗口 / 邮件订阅）。
 * 只放契约，不放实现：这些模块的实现者按此结构实现并接入 AppGraph。
 */

/** 日预报的展示行（UI 用）。缺失项保持 null，由 UI 显示「暂无」，不用 0 当哨兵。 */
data class DaySummary(
    val date: String,
    val label: String,
    val condition: String,
    val minC: Double?,
    val maxC: Double?,
)

// ---------------------------------------------------------------- 图片共享

data class UploadImage(
    val uri: String,
    val mimeType: String,
    val sizeBytes: Long,
)

data class ImageResource(
    val id: String,
    val cityId: String,
    val caption: String? = null,
    val thumbnailUrl: String? = null,
    val imageUrl: String? = null,
    val urlExpiresAt: Long = 0L,
    val createdAt: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val mimeType: String = "image/jpeg",
    val sizeBytes: Long = 0L,
)

data class ImagePage(
    val items: List<ImageResource> = emptyList(),
    val nextCursor: String? = null,
)

// ------------------------------------------------------------ 大模型建议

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

// ------------------------------------------------------------ 邮件订阅（创新项）

data class EmailSubscriptionState(
    val bindingStatus: String = "UNBOUND",
    val maskedEmail: String? = null,
    val verified: Boolean = false,
    val enabled: Boolean = false,
    val revision: Long = 0,
)
