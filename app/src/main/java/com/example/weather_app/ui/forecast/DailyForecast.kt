package com.example.weather_app.ui.forecast

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.weather_app.model.DaySummary
import com.example.weather_app.ui.HomeViewData
import kotlin.math.roundToInt
import com.example.weather_app.ui.common.Ink
import com.example.weather_app.ui.common.Muted
import com.example.weather_app.ui.common.Sky
import com.example.weather_app.ui.common.formatIn
import com.example.weather_app.ui.common.temperatureRange
import com.example.weather_app.ui.common.WeatherGlyph
import com.example.weather_app.HourlyWeather

/**
 * 多日预报列表：每一行都是可点击入口，显示天气、温度范围和当天迷你折线。
 * 点击后把 DaySummary 交给外层导航；筛选函数与该功能放在一起，方便讲解。
 */
/** 按城市时区筛选指定日期的原始逐小时预报，避免设备时区不同造成日期错位。 */
internal fun dailyHourlyForecast(snapshot: com.example.weather_app.model.WeatherSnapshot, date: String): List<HourlyWeather> {
    val zone = java.time.ZoneId.of(snapshot.city.timezone)
    return snapshot.hourly.filter { java.time.Instant.ofEpochMilli(it.timeMillis).atZone(zone).toLocalDate().toString() == date }
        .sortedBy { it.timeMillis }.mapNotNull { hour -> hour.temperatureC?.let { HourlyWeather(hour.timeMillis, it.roundToInt()) } }
}

@Composable
internal fun DailyForecast(home: HomeViewData, onOpenDay: (DaySummary) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        home.days.forEach { day ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(Color.White).border(1.dp, Color(0xFFE9EEF6), RoundedCornerShape(16.dp))
                .clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "查看${day.label}天气详情") { onOpenDay(day) }
                .padding(horizontal = 12.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(day.label, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(day.date, color = Muted, fontSize = 11.sp)
                }
                WeatherGlyph(day.condition, Sky, Modifier.size(30.dp))
                Text(day.condition, color = Muted, fontSize = 12.sp, modifier = Modifier.width(76.dp).padding(start = 8.dp))
                // 每日行内的小曲线和详情页都使用该日期的逐小时温度。
                TemperatureSparkline(home.nativeHourly.filter { formatIn(it.timeMillis, home.timezone, "yyyy-MM-dd") == day.date })
                Text(temperatureRange(day.minC, day.maxC), color = Ink, fontSize = 13.sp)
                Text(" ›", color = Sky, fontSize = 22.sp)
            }
        }
    }
}

@Composable
private fun TemperatureSparkline(forecast: List<HourlyWeather>) {
    val values = forecast.map { it.temperature }
    Canvas(Modifier.width(72.dp).height(32.dp).semantics {
        contentDescription = "全天温度曲线，最低${values.minOrNull() ?: 0}度，最高${values.maxOrNull() ?: 0}度"
    }.padding(horizontal = 4.dp, vertical = 2.dp)) {
        if (values.size > 1) {
            val low = values.minOrNull() ?: return@Canvas
            val range = ((values.maxOrNull() ?: low) - low).coerceAtLeast(1)
            val points = values.mapIndexed { index, value ->
                androidx.compose.ui.geometry.Offset(
                    x = size.width * index / values.lastIndex,
                    y = size.height * (1f - (value - low).toFloat() / range),
                )
            }
            val line = Path().apply {
                moveTo(points.first().x, points.first().y)
                points.drop(1).forEach { lineTo(it.x, it.y) }
            }
            val area = Path().apply {
                addPath(line)
                lineTo(points.last().x, size.height)
                lineTo(points.first().x, size.height)
                close()
            }
            drawPath(area, Brush.verticalGradient(listOf(Sky.copy(alpha = .22f), Sky.copy(alpha = .015f))))
            drawPath(line, Sky, style = Stroke(width = 2.2.dp.toPx()))
            drawCircle(Color.White, 4.dp.toPx(), points[values.indexOf(values.maxOrNull())])
            drawCircle(Color(0xFFEF9E43), 2.5.dp.toPx(), points[values.indexOf(values.maxOrNull())])
        }
    }
}
