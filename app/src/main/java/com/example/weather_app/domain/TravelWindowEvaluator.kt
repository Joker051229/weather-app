package com.example.weather_app.domain

import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import com.example.weather_app.model.HourlyDetail
import com.example.weather_app.model.TravelWindow
import com.example.weather_app.model.UserPreferences
import com.example.weather_app.model.WeatherSnapshot
import com.example.weather_app.core.map

/**
 * ============================================================================
 * 队友接口 3：创新项「出行天气窗口」（需求 FR-017 / FR-018 / API-024）
 * ============================================================================
 * 责任人：创新性功能模块。
 *
 * 纯本地规则，不联网、不调用大模型，与大模型建议模块分工明确：
 * - 输入以区间起点标记的小时数据，降水概率覆盖同一小时；
 * - 输出区间 [start, end)，至少 2 小时；数据缺失的时段不得推荐；
 * - 同一 ruleVersion 的规则变动要在 PR 说明，因为服务端邮件通知会复用同一规则版本。
 *
 * 快照的有效期及白天覆盖由 [evaluateSnapshot] 检查。
 */
interface TravelWindowEvaluator {
    val ruleVersion: String

    fun evaluate(
        hours: List<HourlyDetail>,
        preferences: UserPreferences,
        nowMillis: Long,
    ): AppResult<List<TravelWindow>>
}

private const val HOUR = 3_600_000L
internal const val MAX_RAIN_PERCENT = 30.0
internal const val MAX_WIND_MPS = 8.0

internal fun UserPreferences.validTravelRange() =
    comfortableMinC in -20.0..45.0 && comfortableMaxC in -20.0..45.0 && comfortableMinC < comfortableMaxC

/** 出行窗口规则：筛选温度舒适、降水概率低、风速小的小时，再合并连续时段。 */
class TravelWindowRules : TravelWindowEvaluator {
    override val ruleVersion: String = "travel-window-v1"

    override fun evaluate(
        hours: List<HourlyDetail>,
        preferences: UserPreferences,
        nowMillis: Long,
    ): AppResult<List<TravelWindow>> {
        if (!preferences.validTravelRange()) return AppResult.Failure(AppError.InvalidInput, "舒适温度范围无效")
        // 第一步：只保留未来范围内、时间唯一且三个指标全部满足的原始小时。
        val suitable = hours.filter { it.timeMillis in nowMillis..(nowMillis + 23 * HOUR) }
            .groupBy { it.timeMillis }.values.mapNotNull { it.singleOrNull() }
            .filter { hour ->
                hour.temperatureC?.let { it in preferences.comfortableMinC..preferences.comfortableMaxC } == true &&
                    hour.precipitationProbabilityPercent?.let { it >= 0 && it < MAX_RAIN_PERCENT } == true &&
                    hour.windSpeedMps?.let { it >= 0 && it < MAX_WIND_MPS } == true
            }.sortedBy { it.timeMillis }
        val windows = mutableListOf<TravelWindow>()
        var start: Long? = null
        var end = 0L
        fun finish() {
            val from = start ?: return
            if (end - from >= 2 * HOUR) windows += TravelWindow(from, end, "温度舒适，降雨概率和风速较低", "")
        }
        // 第二步：连续时刻合并为窗口，只输出至少两小时的时段，最多推荐三段。
        for (hour in suitable) {
            if (start == null || hour.timeMillis != end) {
                finish()
                if (windows.size == 3) break
                start = hour.timeMillis
            }
            end = hour.timeMillis + HOUR
        }
        if (windows.size < 3) finish()
        return AppResult.Success(windows)
    }
}

/** 只推荐完整落在日出日落之间的原生小时，缓存过期时停止推荐。 */
fun TravelWindowEvaluator.evaluateSnapshot(
    snapshot: WeatherSnapshot,
    preferences: UserPreferences,
    nowMillis: Long,
): AppResult<List<TravelWindow>> {
    if (nowMillis !in snapshot.fetchedAt until snapshot.forecastExpiresAt)
        return AppResult.Failure(AppError.Unavailable, "预报已过期，请刷新天气")
    val daylight = snapshot.daily.mapNotNull { day ->
        val rise = day.sunriseMillis ?: return@mapNotNull null
        val set = day.sunsetMillis ?: return@mapNotNull null
        if (rise < set) rise to set else null
    }
    if (snapshot.hourly.isEmpty() || daylight.isEmpty())
        return AppResult.Failure(AppError.CoverageMissing, "小时预报或日出日落数据不足")
    val samplesByTime = snapshot.hourly.groupBy { it.timeMillis }
    val daytimeHours = snapshot.hourly
        .filter { hour -> daylight.any { (rise, set) -> hour.timeMillis in rise..(set - HOUR) } }
        .map { hour ->
            // Open-Meteo reports precipitation probability at the end of its one-hour interval.
            val endingSample = samplesByTime[hour.timeMillis + HOUR]?.singleOrNull()
            hour.copy(precipitationProbabilityPercent = endingSample?.precipitationProbabilityPercent)
        }
    return evaluate(daytimeHours, preferences, nowMillis)
        .map { windows -> windows.map { it.copy(snapshotId = snapshot.snapshotId) } }
}
