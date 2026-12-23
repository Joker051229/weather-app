package com.example.weather_app.ui.forecast

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.weather_app.HourlyWeather
import com.example.weather_app.model.DaySummary
import com.example.weather_app.ui.HomeViewData
import com.example.weather_app.ui.common.*
import kotlin.math.roundToInt

/** 按城市时区筛选指定日期的原始逐小时预报，避免设备时区不同造成日期错位。 */
internal fun dailyHourlyForecast(snapshot: com.example.weather_app.model.WeatherSnapshot, date: String): List<HourlyWeather> {
    val zone = java.time.ZoneId.of(snapshot.city.timezone)
    return snapshot.hourly.filter { java.time.Instant.ofEpochMilli(it.timeMillis).atZone(zone).toLocalDate().toString() == date }
        .sortedBy { it.timeMillis }.mapNotNull { hour -> hour.temperatureC?.let { HourlyWeather(hour.timeMillis, it.roundToInt()) } }
}

/** 多日预报：日期、天气图标与高低温共用相同列宽和坐标，横滑时整体同步移动。 */
@Composable
internal fun DailyForecast(home: HomeViewData, onOpenDay: (DaySummary) -> Unit) {
    val warm = Color(0xFFE7A357)
    val cool = Color(0xFF4C9DAB)
    Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.background(Brush.verticalGradient(listOf(Color(0xFFEBF3FB), Color.White))).padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("多日气温走势", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("● 最高", color = warm, fontSize = 11.sp)
                    Text("● 最低", color = cool, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.height(18.dp))
            if (home.days.isEmpty()) {
                Text("暂无多日预报", color = Muted, modifier = Modifier.padding(12.dp))
            } else {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val chartWidth = maxOf(maxWidth, 68.dp * home.days.size)
                    val columnWidth = chartWidth / home.days.size
                    // 每日列和两条曲线放在同一个滚动容器，防止日期与温度点错位。
                    Box(Modifier.horizontalScroll(rememberScrollState())) {
                        Box(Modifier.width(chartWidth).height(270.dp)) {
                            Row {
                                home.days.forEach { day ->
                                    Column(
                                        Modifier.width(columnWidth).fillMaxHeight()
                                            .clickable(role = Role.Button, onClickLabel = "查看${day.label}天气详情") { onOpenDay(day) }
                                            .semantics { contentDescription = "${day.label}，${day.date}，${day.condition}，最高${day.maxC?.roundToInt()?.toString() ?: "暂无"}度，最低${day.minC?.roundToInt()?.toString() ?: "暂无"}度" },
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(day.label, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text(day.date.drop(5).replace('-', '/'), color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp))
                                        Text(day.condition, color = Ink.copy(alpha = .75f), fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 15.dp))
                                        WeatherGlyph(day.condition, cool, Modifier.padding(top = 5.dp).size(32.dp))
                                        Spacer(Modifier.weight(1f))
                                        Text("详情 ›", color = cool, fontSize = 10.sp, modifier = Modifier.padding(bottom = 4.dp))
                                    }
                                }
                            }
                            // 高低温使用同一纵轴范围；null 只留空，曲线在缺失处断开，不补造数值。
                            Canvas(Modifier.fillMaxWidth().padding(top = 125.dp).height(120.dp)) {
                                val temperatures = home.days.flatMap { listOfNotNull(it.maxC, it.minC) }.filter { it.isFinite() }
                                val low = temperatures.minOrNull() ?: return@Canvas
                                val high = temperatures.maxOrNull() ?: return@Canvas
                                val cell = size.width / home.days.size
                                fun series(values: List<Double?>, color: Color, above: Boolean) {
                                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                        this.color = color.toArgb(); textSize = 14.sp.toPx(); textAlign = Paint.Align.CENTER
                                        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                                    }
                                    var run = mutableListOf<androidx.compose.ui.geometry.Offset>()
                                    fun finish() {
                                        if (run.size > 1) drawPath(forecastCurve(run), color, style = Stroke(width = 2.5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
                                        run = mutableListOf()
                                    }
                                    values.forEachIndexed { index, value ->
                                        if (value == null || !value.isFinite()) { finish(); return@forEachIndexed }
                                        val point = androidx.compose.ui.geometry.Offset(cell * (index + .5f), 24.dp.toPx() + (size.height - 48.dp.toPx()) * forecastTemperatureFraction(value, low, high))
                                        run += point
                                        drawCircle(Color.White, 5.dp.toPx(), point)
                                        drawCircle(color, 3.dp.toPx(), point)
                                        drawContext.canvas.nativeCanvas.drawText("${value.roundToInt()}°", point.x, point.y + if (above) -12.dp.toPx() else 23.dp.toPx(), paint)
                                    }
                                    finish()
                                }
                                series(home.days.map { it.maxC }, warm, true)
                                series(home.days.map { it.minC }, cool, false)
                            }
                        }
                    }
                }
                Text("左右滑动查看 · 点击日期进入详情", color = Muted, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp))
            }
        }
    }
}
