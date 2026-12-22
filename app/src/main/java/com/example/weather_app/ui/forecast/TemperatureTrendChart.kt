package com.example.weather_app.ui.forecast

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import kotlin.math.roundToInt
import com.example.weather_app.ui.common.Ink
import com.example.weather_app.ui.common.Muted
import com.example.weather_app.ui.common.Sky
import com.example.weather_app.ui.common.hourLabel
import com.example.weather_app.ui.common.dateTimeLabel
import com.example.weather_app.HourlyWeather

/**
 * 天气趋势核心绘图组件：24 小时趋势和每日详情共用同一套 Canvas 实现。
 * 实现顺序：温度数组 → 画布坐标 → Path 折线与渐变 → 点按/拖动选点。
 * 这里绘制的是逐小时采样点连接的折线，不会向接口补造温度。
 */
/** 把点击或拖动位置换算为数据下标，并限制在有效范围内。 */
internal fun temperatureIndexAt(x: Float, width: Float, count: Int): Int =
    if (count <= 1 || width <= 0f) 0 else ((x / width).coerceIn(0f, 1f) * (count - 1)).roundToInt()

@Composable
internal fun TemperatureTrendChart(forecast: List<HourlyWeather>, wholeDay: Boolean = false, accent: Color = Sky, timezone: String = java.time.ZoneId.systemDefault().id) {
    // 第一步：提取温度极值，作为纵轴上下边界；selectedIndex 保存当前选中的时刻。
    val values = forecast.map { it.temperature }
    val low = values.minOrNull() ?: 0
    val high = values.maxOrNull() ?: 0
    var selectedIndex by remember(forecast) { mutableStateOf(0) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                Column {
                    Text("气温变化", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("拖动曲线查看时刻与温度", color = Muted, fontSize = 12.sp)
                }
                Text("${low}°  —  ${high}°", color = accent, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            val selected = forecast.getOrNull(selectedIndex)
            selected?.let { point ->
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = .07f)).padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (wholeDay) hourLabel(point.timeMillis, timezone) else dateTimeLabel(point.timeMillis, timezone),
                        color = Muted, fontSize = 12.sp)
                    Text("${point.temperature}°C", color = accent, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth()) {
            Column(Modifier.width(40.dp).height(190.dp).padding(vertical = 8.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text("${high}°", color = Muted, fontSize = 12.sp)
                Text("%.1f°".format((high.toDouble() + low) / 2), color = Muted, fontSize = 12.sp)
                Text("${low}°", color = Muted, fontSize = 12.sp)
            }
            Spacer(Modifier.width(8.dp))
            Canvas(
                Modifier.weight(1f).height(190.dp).padding(horizontal = 5.dp)
                    // 第二步：监听点击和水平拖动，更新选中的时刻，Compose 随状态自动重绘。
                    .pointerInput(forecast) {
                        detectTapGestures { tap ->
                            selectedIndex = temperatureIndexAt(tap.x, size.width.toFloat(), forecast.size)
                        }
                    }
                    .pointerInput(forecast) {
                        detectHorizontalDragGestures(
                            onDragStart = { start -> selectedIndex = temperatureIndexAt(start.x, size.width.toFloat(), forecast.size) },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                selectedIndex = temperatureIndexAt(change.position.x, size.width.toFloat(), forecast.size)
                            },
                        )
                    }
                    .semantics {
                        contentDescription = "${if (wholeDay) "当天0点至23点" else "从现在到24小时后"}的气温曲线，最低${low}摄氏度，最高${high}摄氏度；可点按或拖动查看每小时温度"
                        if (forecast.size > 1) {
                            progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(selectedIndex.toFloat(), 0f..forecast.lastIndex.toFloat(), (forecast.size - 2).coerceAtLeast(0))
                            setProgress { value ->
                                selectedIndex = value.roundToInt().coerceIn(0, forecast.lastIndex)
                                true
                            }
                        }
                    },
            ) {
                if (values.size > 1) {
                    val padding = 12.dp.toPx()
                    val chartHeight = size.height - padding * 2
                    val range = (high - low).coerceAtLeast(1)
                    repeat(4) { index ->
                        val y = padding + chartHeight * index / 3f
                        drawLine(Color(0xFFE9EEF7), androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 1.dp.toPx())
                    }
                    // 第三步：X 按数据顺序均分，Y 按温度比例换算；画布 Y 向下，因此用 high - value。
                    val points = values.mapIndexed { index, value ->
                        androidx.compose.ui.geometry.Offset(
                            x = size.width * index / values.lastIndex,
                            y = if (high == low) size.height / 2f else padding + chartHeight * (high - value).toFloat() / range,
                        )
                    }
                    // 第四步：用 Path 连接采样点形成折线，再闭合出区域绘制渐变填充。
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
                    drawPath(area, Brush.verticalGradient(listOf(accent.copy(alpha = .18f), accent.copy(alpha = .01f))))
                    drawPath(line, accent, style = Stroke(width = 3.dp.toPx()))
                    // 第五步：在选中的采样点绘制竖线与高亮圆点，配合上方显示具体时间和温度。
                    val selectedPoint = points[selectedIndex.coerceIn(points.indices)]
                    drawLine(accent.copy(alpha = .4f), androidx.compose.ui.geometry.Offset(selectedPoint.x, 0f), androidx.compose.ui.geometry.Offset(selectedPoint.x, size.height), 1.dp.toPx())
                    points.forEachIndexed { index, point ->
                        if (index == selectedIndex || index % 3 == 0 || index == points.lastIndex) {
                            drawCircle(Color.White, 5.dp.toPx(), point)
                            drawCircle(if (index == selectedIndex) Color(0xFFEF9E43) else accent, 4.dp.toPx(), point)
                        }
                    }
                }
            }
            }
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.width(48.dp))
                val ticks = if (forecast.isEmpty()) emptyList() else listOf(0, forecast.lastIndex / 4, forecast.lastIndex / 2, forecast.lastIndex * 3 / 4, forecast.lastIndex).distinct()
                androidx.compose.ui.layout.Layout(
                    modifier = Modifier.weight(1f).padding(horizontal = 5.dp),
                    content = {
                        ticks.forEach { index ->
                            Text(hourLabel(forecast[index].timeMillis, timezone), color = Muted, fontSize = 10.sp)
                        }
                    },
                ) { measurables, constraints ->
                    val labels = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
                    val width = constraints.maxWidth
                    layout(width, labels.maxOfOrNull { it.height } ?: 0) {
                        labels.forEachIndexed { i, label ->
                            val x = width * ticks[i] / forecast.lastIndex.coerceAtLeast(1)
                            label.placeRelative((x - label.width / 2).coerceIn(0, (width - label.width).coerceAtLeast(0)), 0)
                        }
                    }
                }
            }
        }
    }
}
