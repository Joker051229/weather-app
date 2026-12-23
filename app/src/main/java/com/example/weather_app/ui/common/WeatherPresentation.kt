package com.example.weather_app.ui.common

import androidx.compose.ui.graphics.Color
import com.example.weather_app.model.DaySummary
import com.example.weather_app.feature.HomeViewData
import kotlin.math.roundToInt
import com.example.weather_app.HourlyWeather

/**
 * 共用展示工具：主题颜色、天气到颜色的映射，以及按城市时区显示时间。
 * 这里只做显示转换，不发网络请求；缺失数值显示“暂无”。
 */
internal val Ink = Color(0xFF142A4F)
internal val Muted = Color(0xFF8996AA)
internal val Sky = Color(0xFF527DEB)
internal val Paper = Color(0xFFF4F7FC)

internal fun weatherDetailColors(condition: String): Pair<Color, Color> = when {
    condition.contains("雷") -> Color(0xFFE8EBF3) to Color(0xFF626F91)
    condition.contains("雪") -> Color(0xFFE7F4F6) to Color(0xFF3F8296)
    condition.contains("雨") -> Color(0xFFE6EFF3) to Color(0xFF527F98)
    condition.contains("阴") -> Color(0xFFEDF1F3) to Color(0xFF6B8590)
    else -> Color(0xFFEAF0FD) to Sky
}

/** 用相同时间戳匹配天气和温度，避免逐小时列表中图标与温度错位。 */
internal fun conditionAt(home: HomeViewData, hour: HourlyWeather): String =
    home.hourlyConditions[hour.timeMillis] ?: "未知天气"

internal fun Int?.valueOrDash(unit: String = ""): String = this?.let { "$it$unit" } ?: "暂无"

/** FR-002：风速（m/s）与风力级必须分开呈现，不能只给级数。 */
internal fun windSpeedHint(windSpeedMps: Double?): String =
    windSpeedMps?.let { "%.1f m/s".format(it) } ?: "风速暂无"

/** 按城市时区格式化（FR-010），不依赖设备时区。 */
internal fun formatIn(millis: Long, timezone: String, pattern: String): String {
    val zone = runCatching { java.time.ZoneId.of(timezone) }.getOrDefault(java.time.ZoneId.systemDefault())
    return java.time.Instant.ofEpochMilli(millis).atZone(zone)
        .format(java.time.format.DateTimeFormatter.ofPattern(pattern))
}

internal fun hourLabel(millis: Long, timezone: String): String = formatIn(millis, timezone, "HH:mm")

internal fun dateTimeLabel(millis: Long, timezone: String): String = formatIn(millis, timezone, "M月d日 HH:mm")

internal fun temperatureRange(minC: Double?, maxC: Double?): String {
    val low = minC?.let { "${it.roundToInt()}°" } ?: "—"
    val high = maxC?.let { "${it.roundToInt()}°" } ?: "—"
    return "$low / $high"
}

/** 日预报标题：按实际返回天数显示（FR-009：只有 3 天就写「未来3天」，不硬编码五天）。 */
internal fun daySectionTitle(days: List<DaySummary>): String =
    if (days.isEmpty()) "多日预报" else "未来${days.size}天"
