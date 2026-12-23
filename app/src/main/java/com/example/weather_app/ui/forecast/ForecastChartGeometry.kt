package com.example.weather_app.ui.forecast

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path

/** 温度映射到纵轴的比例：高温在上，低温在下；全程同温时居中显示。 */
internal fun forecastTemperatureFraction(value: Double, low: Double, high: Double): Float =
    if (high <= low) .5f else ((high - value) / (high - low)).toFloat().coerceIn(0f, 1f)

/** 每段使用水平切线的三次贝塞尔曲线，平滑连接真实采样点且不越过相邻温度极值。 */
internal fun forecastCurve(points: List<Offset>): Path = Path().apply {
    if (points.isNotEmpty()) {
        moveTo(points.first().x, points.first().y)
        points.zipWithNext().forEach { (from, to) ->
            val middle = (from.x + to.x) / 2f
            cubicTo(middle, from.y, middle, to.y, to.x, to.y)
        }
    }
}
