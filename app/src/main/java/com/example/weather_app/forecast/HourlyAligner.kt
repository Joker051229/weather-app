package com.example.weather_app.forecast

import com.example.weather_app.HourlyWeather
import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import com.example.weather_app.model.HourlyDetail
import com.example.weather_app.model.WeatherSnapshot
import kotlin.math.roundToInt

/**
 * 25 点对齐（需求 6.3「25点兼容规则」）。
 *
 * 规则摘要：
 * 1. t0 取当前天气的 observedAt，第 0 点使用真实当前温度，绝不复制成第 1 点；
 * 2. i=1..24 的目标时刻为 t0+i×1h：有精确样本直接取，否则仅在左右两个完整小时样本之间线性插值；
 * 3. 不允许外推、不补零、不复用末值；覆盖不足返回 CoverageMissing；
 * 4. 插值存在时 derived=true，并在 UI 说明「温度曲线按小时对齐估算」；
 * 5. 类别类字段（天气码、降水概率、风速）不插值，取目标时刻对应的原生小时记录。
 */
object HourlyAligner {

    const val POINT_COUNT = 25
    private const val HOUR_MS = 3_600_000L

    data class Aligned(
        val points: List<HourlyWeather>,
        val details: List<HourlyDetail>,
        val derived: Boolean,
        val interpolatedCount: Int,
        val basis: String,
    )

    fun align(snapshot: WeatherSnapshot): AppResult<Aligned> {
        val current = snapshot.current ?: return AppResult.Failure(AppError.CoverageMissing, "缺少当前天气观测")
        val currentTemp = current.temperatureC
            ?: return AppResult.Failure(AppError.CoverageMissing, "当前温度缺失，无法生成趋势起点")

        val samples = snapshot.hourly.sortedBy { it.timeMillis }
        if (samples.isEmpty()) return AppResult.Failure(AppError.CoverageMissing, "缺少逐小时预报")
        if (!isStrictlyAscendingAndUnique(samples)) {
            return AppResult.Failure(AppError.InvalidPayload, "逐小时预报时间戳重复或未严格升序")
        }

        val t0 = current.observedAt
        val points = ArrayList<HourlyWeather>(POINT_COUNT)
        val usedDetails = LinkedHashMap<Long, HourlyDetail>()
        var interpolated = 0

        points += HourlyWeather(t0, currentTemp.roundToInt())
        nearestDetail(samples, t0)?.let { usedDetails[it.timeMillis] = it }

        for (index in 1 until POINT_COUNT) {
            val target = t0 + index * HOUR_MS
            val exact = samples.firstOrNull { it.timeMillis == target }
            if (exact != null) {
                val temp = exact.temperatureC
                    ?: return AppResult.Failure(AppError.CoverageMissing, "第 ${index} 点温度缺失")
                points += HourlyWeather(target, temp.roundToInt())
                usedDetails[exact.timeMillis] = exact
                continue
            }

            val left = samples.lastOrNull { it.timeMillis < target && it.temperatureC != null }
            val right = samples.firstOrNull { it.timeMillis > target && it.temperatureC != null }
            if (left == null || right == null) {
                return AppResult.Failure(
                    AppError.CoverageMissing,
                    "第 ${index} 点（+${index}h）缺少左右样本，无法插值",
                )
            }
            val t1 = left.temperatureC!!
            val t2 = right.temperatureC!!
            if (right.timeMillis - left.timeMillis > HOUR_MS * 2) {
                return AppResult.Failure(
                    AppError.CoverageMissing,
                    "第 ${index} 点附近缺少连续逐小时样本，无法安全插值",
                )
            }
            val fraction = (target - left.timeMillis).toDouble() / (right.timeMillis - left.timeMillis).toDouble()
            val interpolatedTemp = t1 + (t2 - t1) * fraction
            points += HourlyWeather(target, interpolatedTemp.roundToInt())
            usedDetails[left.timeMillis] = left
            usedDetails[right.timeMillis] = right
            interpolated++
        }

        val derived = interpolated > 0
        return AppResult.Success(
            Aligned(
                points = points,
                details = usedDetails.values.sortedBy { it.timeMillis },
                derived = derived,
                interpolatedCount = interpolated,
                basis = if (derived) "温度曲线按小时对齐估算（$interpolated 点插值）" else "逐小时原生样本",
            ),
        )
    }

    fun pointsOfRange(points: List<HourlyWeather>, range: com.example.weather_app.model.HourRange): List<HourlyWeather> {
        if (points.isEmpty()) return emptyList()
        val from = range.fromIndex.coerceIn(0, points.lastIndex)
        val to = range.toIndex.coerceIn(0, points.lastIndex)
        if (from > to) return emptyList()
        return points.subList(from, to + 1).toList()
    }

    private fun nearestDetail(samples: List<HourlyDetail>, timeMillis: Long): HourlyDetail? =
        samples.minByOrNull { kotlin.math.abs(it.timeMillis - timeMillis) }
            ?.takeIf { kotlin.math.abs(it.timeMillis - timeMillis) <= HOUR_MS / 2 }

    private fun isStrictlyAscendingAndUnique(samples: List<HourlyDetail>): Boolean {
        for (index in 1 until samples.size) {
            if (samples[index].timeMillis <= samples[index - 1].timeMillis) return false
        }
        return true
    }
}
