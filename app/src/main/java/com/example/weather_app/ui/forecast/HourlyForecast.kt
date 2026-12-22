package com.example.weather_app.ui.forecast

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.weather_app.ui.common.Ink
import com.example.weather_app.ui.common.Muted
import com.example.weather_app.ui.common.Sky
import com.example.weather_app.ui.common.hourLabel
import com.example.weather_app.ui.common.WeatherGlyph
import com.example.weather_app.HourlyWeather

/**
 * 首页逐小时预报入口：横向展示时刻、天气图标和温度，并绘制温度折线。
 * 点击整个组件进入 24 小时趋势页；此处只展示传入的数据。
 */
@Composable
internal fun HourlyForecast(
    forecast: List<HourlyWeather>,
    timezone: String,
    conditionOf: (HourlyWeather) -> String,
    onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            forecast.forEach { hour ->
                val hourCondition = conditionOf(hour)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(hourLabel(hour.timeMillis, timezone), color = Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(9.dp))
                    WeatherGlyph(hourCondition, if (hourCondition.contains("雨")) Sky else Color(0xFFE9AE39), Modifier.size(22.dp))
                    Spacer(Modifier.height(7.dp))
                    Text("${hour.temperature}°", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        // 天气趋势展示：横坐标按预报顺序排列，纵坐标把温度映射为画布高度。
        Canvas(Modifier.fillMaxWidth().height(54.dp)) {
            if (forecast.size > 1) {
                val values = forecast.map { it.temperature }
                val range = (values.maxOrNull()!! - values.minOrNull()!!).coerceAtLeast(1)
                val points = values.mapIndexed { index, value ->
                    androidx.compose.ui.geometry.Offset(
                        x = size.width * index / (values.lastIndex),
                        y = size.height * (1f - (value - values.minOrNull()!!).toFloat() / range),
                    )
                }
                val path = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    points.drop(1).forEach { lineTo(it.x, it.y) }
                }
                drawPath(path, Sky, style = Stroke(width = 2.dp.toPx()))
                points.forEach { drawCircle(Sky, radius = 3.dp.toPx(), center = it) }
            }
        }
    }
}
