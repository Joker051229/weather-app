package com.example.weather_app.ui.forecast

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.weather_app.HourlyWeather
import com.example.weather_app.forecast.WeatherCodes
import com.example.weather_app.model.HourlyDetail
import com.example.weather_app.ui.common.*
import kotlin.math.roundToInt

/** 把点击或拖动位置换算为数据下标，并限制在有效范围内。 */
//接收逐小时温度 → 计算坐标 → 绘制折线 → 处理触摸 → 显示选中时刻的数据
internal fun temperatureIndexAt(x: Float, width: Float, count: Int): Int =
    if (count <= 1 || width <= 0f) 0 else ((x / width).coerceIn(0f, 1f) * (count - 1)).roundToInt()

/**
 * 逐小时天气图：时间、天气图标、温度曲线和风速按相同列宽对齐。
 * 普通横滑浏览后续小时，点按选择时刻，长按曲线后拖动可连续读数。
 * 温度来自接口原始样本；贝塞尔路径只用于连接点的视觉平滑，不生成新的预报数据。
 */
@Composable
internal fun TemperatureTrendChart(
    forecast: List<HourlyWeather>,
    wholeDay: Boolean = false,
    accent: Color = Sky,
    timezone: String = java.time.ZoneId.systemDefault().id,
    details: List<HourlyDetail> = emptyList(),
) {
    val values = forecast.map { it.temperature }
    val low = values.minOrNull() ?: 0
    val high = values.maxOrNull() ?: 0
    var selectedIndex by remember(forecast) { mutableStateOf(0) }//创建 Compose 可观察的状态
    val detailsByTime = remember(details) { details.associateBy { it.timeMillis } }
    Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.background(Brush.verticalGradient(listOf(accent.copy(alpha = .10f), Color.White))).padding(vertical = 18.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(if (wholeDay) "当天逐小时天气" else "未来24小时天气", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("左右滑动查看 · 点击时刻选择", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp))
                }
                Text("${low}° / ${high}°", color = accent, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            // 显示选中的时间、温度和纵轴范围。
            val selected = forecast.getOrNull(selectedIndex)//这句根据下标找到当前选中的预报
            selected?.let { point ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(dateTimeLabel(point.timeMillis, timezone), color = Muted, fontSize = 12.sp)
                    Text("${point.temperature}°C", color = accent, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)//显示选中时刻的温度
                }
            }
            if (forecast.isEmpty()) {
                Text("逐小时数据暂不可用", color = Muted, modifier = Modifier.padding(18.dp))
            } else {
                BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    val contentWidth = maxOf(maxWidth, 72.dp * forecast.size)
                    val columnWidth = contentWidth / forecast.size
                    // 所有信息与曲线共用滚动容器，横滑时每列时间和温度点始终对齐。
                    Box(Modifier.horizontalScroll(rememberScrollState())) {
                        Box(Modifier.width(contentWidth).height(286.dp)) {
                            Box(Modifier.offset(x = columnWidth * selectedIndex).width(columnWidth).fillMaxHeight()
                                .padding(horizontal = 3.dp).clip(RoundedCornerShape(18.dp)).background(accent.copy(alpha = .09f)))
                            Row {
                                forecast.forEachIndexed { index, point ->
                                    val detail = detailsByTime[point.timeMillis]
                                    val condition = detail?.conditionCode?.let { WeatherCodes.of(it).text } ?: "未知天气"
                                    Column(
                                        Modifier.width(columnWidth).fillMaxHeight().clickable { selectedIndex = index }
                                            .semantics(mergeDescendants = true) { contentDescription = "${dateTimeLabel(point.timeMillis, timezone)}，$condition，${point.temperature}摄氏度" }
                                            .padding(top = 12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(hourLabel(point.timeMillis, timezone), color = if (index == selectedIndex) accent else Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                        Text(formatIn(point.timeMillis, timezone, "M/d"), color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 3.dp))
                                        Text(condition, color = Ink.copy(alpha = .8f), fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 12.dp))
                                        WeatherGlyph(condition, accent, Modifier.padding(top = 5.dp).size(30.dp))
                                        Spacer(Modifier.weight(1f))
                                        Text(detail?.windSpeedMps?.let { "%.1f m/s".format(it) } ?: "风速暂无", color = Muted, fontSize = 10.sp)
                                        Text(detail?.precipitationProbabilityPercent?.let { "降水 ${it.roundToInt()}%" } ?: "降水暂无", color = accent, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
                                    }
                                }
                            }
                            Canvas(Modifier.fillMaxWidth().padding(top = 116.dp).height(112.dp)
                                .pointerInput(forecast) {
                                    detectTapGestures { tap ->
                                        val cell = size.width.toFloat() / forecast.size
                                        selectedIndex = temperatureIndexAt(tap.x - cell / 2f, size.width - cell, forecast.size)
                                    }
                                }
                                .pointerInput(forecast) {
                                    // 长按后拖动选点，普通横滑仍交给外层滚动，避免两种手势冲突。
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { start ->
                                            val cell = size.width.toFloat() / forecast.size
                                            selectedIndex = temperatureIndexAt(start.x - cell / 2f, size.width - cell, forecast.size)
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val cell = size.width.toFloat() / forecast.size
                                            selectedIndex = temperatureIndexAt(change.position.x - cell / 2f, size.width - cell, forecast.size)
                                        },
                                    )
                                }
                                .semantics {
                                    contentDescription = "逐小时温度曲线，最低${low}摄氏度，最高${high}摄氏度；点按或长按后拖动查看温度"
                                    if (forecast.size > 1) {
                                        progressBarRangeInfo = ProgressBarRangeInfo(selectedIndex.toFloat(), 0f..forecast.lastIndex.toFloat(), (forecast.size - 2).coerceAtLeast(0))
                                        setProgress { value -> selectedIndex = value.roundToInt().coerceIn(0, forecast.lastIndex); true }
                                    }
                                },
                            ) {
                                // X 在每列中心，Y 按实际温度比例计算；全程同温时放在中线。
                                val cell = size.width / forecast.size
                                val points = values.mapIndexed { index, value -> Offset(cell * (index + .5f), 28.dp.toPx() + (size.height - 52.dp.toPx()) * forecastTemperatureFraction(value.toDouble(), low.toDouble(), high.toDouble())) }
                                val line = forecastCurve(points)
                                val area = Path().apply { addPath(line); lineTo(points.last().x, size.height); lineTo(points.first().x, size.height); close() }
                                drawPath(area, Brush.verticalGradient(listOf(accent.copy(alpha = .14f), accent.copy(alpha = 0f))))
                                drawPath(line, accent, style = Stroke(width = 2.5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
                                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ink.toArgb(); textSize = 14.sp.toPx(); textAlign = Paint.Align.CENTER; typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL) }
                                // 在选中采样点上绘制高亮圆点，配合上方显示具体时间和温度。
                                points.forEachIndexed { index, point ->
                                    drawCircle(Color.White, 4.5.dp.toPx(), point)
                                    drawCircle(if (index == selectedIndex) Color(0xFFE8A156) else accent, 2.8.dp.toPx(), point)
                                    drawContext.canvas.nativeCanvas.drawText("${values[index]}°", point.x, point.y - 13.dp.toPx(), paint)
                                }
                            }
                        }
                    }
                }
                Text("风速 m/s · 降水概率 % · 长按曲线可拖动读数", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp))
            }
        }
    }
}
