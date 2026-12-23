package com.example.weather_app.feature

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.weather_app.HourlyWeather
import com.example.weather_app.R
import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import com.example.weather_app.forecast.WeatherCodes
import com.example.weather_app.model.DailyForecast
import com.example.weather_app.model.DaySummary
import com.example.weather_app.model.ForecastViewData
import com.example.weather_app.model.HourlyDetail
import com.example.weather_app.model.WeatherSnapshot
import com.example.weather_app.ui.common.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 天气趋势展示：本功能的页面、处理和数据实现集中在本文件。
 * 讲解顺序：TrendScreen() / DailyWeatherDetailScreen() → TemperatureTrendChart() → forecastCurve()。
 * 公共数据结构在 model/，页面切换在 ui/WeatherApp.kt；服务端仍独立运行。
 */

// ========================================================================
// 1. 未来 24 小时页面入口
// ========================================================================

/**
 * 未来 24 小时趋势页：接收 Repository 筛选后的 ForecastViewData。
 * 上方按时间列对齐天气、曲线和风速/降水，下方保留可滚动的逐小时列表；数据不足时显示提示。
 */
@Composable
internal fun TrendScreen(
    home: HomeViewData?,
    forecast: ForecastViewData?,
    unavailableReason: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), contentDescription = "返回天气首页", tint = Sky) }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("24小时温度趋势", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "${home?.cityName ?: "当前城市"} · 未来 24 小时",
                    color = Muted,
                    fontSize = 12.sp,
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        if (forecast == null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text("趋势暂不可用", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        unavailableReason ?: "该城市的逐小时预报覆盖不足。",
                        color = Muted,
                        fontSize = 12.sp,
                    )
                }
            }
            return@Column
        }

        // 图表和逐小时列表放在同一滚动容器中，列表随页面向下滚动。
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item {
                TemperatureTrendChart(forecast.allPoints, accent = weatherDetailColors(home?.condition.orEmpty()).second, timezone = forecast.timezone, details = forecast.allDetails)
                if (forecast.derived) {
                    Text("温度曲线按小时对齐估算", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "未来24小时逐小时预报",
                    color = Ink,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            items(forecast.allPoints.size) { index ->
                val hour = forecast.allPoints[index]
                val previous = forecast.allPoints.getOrNull(index - 1)?.temperature ?: hour.temperature
                val change = hour.temperature - previous
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        dateTimeLabel(hour.timeMillis, forecast.timezone),
                        color = Ink,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(18.dp))
                    Text("${hour.temperature}°", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(16.dp))
                    Text(
                        if (index == 0 || change == 0) "—" else "%+d°".format(change),
                        color = Muted,
                        fontSize = 12.sp,
                        modifier = Modifier.width(38.dp),
                    )
                }
                androidx.compose.material3.HorizontalDivider(color = Ink.copy(alpha = .07f))
            }
        }
    }
}

// ========================================================================
// 2. 每日天气详情入口
// ========================================================================

/**
 * 每日天气详情：从同一份天气快照读取当天最高/最低温、日照、紫外线和日出日落。
 * 按所选日期筛出逐小时温度，复用 TemperatureTrendChart 展示温度变化。
 */
@Composable
internal fun DailyWeatherDetailScreen(snapshot: com.example.weather_app.model.WeatherSnapshot, day: DaySummary, modifier: Modifier = Modifier, onBack: () -> Unit) {
    val (surface, accent) = weatherDetailColors(day.condition)
    val hourly = remember(snapshot, day.date) { dailyHourlyForecast(snapshot, day.date) }
    LazyColumn(modifier.fillMaxSize().background(Brush.verticalGradient(listOf(surface, Paper, Paper))).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), contentDescription = "返回天气首页", tint = accent) }
                Column {
                    Text("每日天气详情", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text("${snapshot.city.name} · ${day.date} · ${day.label}", color = Muted, fontSize = 12.sp)
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = surface), shape = RoundedCornerShape(22.dp), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    WeatherGlyph(day.condition, accent, Modifier.size(60.dp))
                    Text(day.condition, color = Ink, fontSize = 23.sp)
                    Text(temperatureRange(day.minC, day.maxC), color = accent, fontSize = 32.sp, fontWeight = FontWeight.Light)
                    val daily = snapshot.daily.firstOrNull { it.date == day.date }
                    Text("日照 ${daily?.sunshineHours?.let { "%.1f小时".format(it) } ?: "暂无"} · 紫外线 ${daily?.uvIndex?.let { "%.1f".format(it) } ?: "暂无"}", color = Muted, fontSize = 12.sp)
                    val zone = snapshot.city.timezone
                    val sunrise = daily?.sunriseMillis?.let { hourLabel(it, zone) } ?: "暂无"
                    val sunset = daily?.sunsetMillis?.let { hourLabel(it, zone) } ?: "暂无"
                    Text("日出 $sunrise · 日落 $sunset", color = Muted, fontSize = 12.sp)
                }
            }
        }
        if (hourly.size > 1) {
            item { TemperatureTrendChart(hourly, wholeDay = true, accent = accent, timezone = snapshot.city.timezone, details = snapshot.hourly) }
        } else {
            item { Text("该日期逐小时温度暂不可用", color = Muted) }
        }
    }
}

// ========================================================================
// 3. 首页逐小时预报入口
// ========================================================================

/** 首页小时速览：参考天气应用的横向时间列；完整曲线和选点交互放在趋势详情。 */
@Composable
internal fun HourlyForecast(
    forecast: List<HourlyWeather>,
    timezone: String,
    conditionOf: (HourlyWeather) -> String,
    onClick: () -> Unit,
) {
    Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Row(
            Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color(0xFFEDF4FB), Color(0xFFF3F8F7))))
                .horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 17.dp),
        ) {
            forecast.forEach { hour ->
                val condition = conditionOf(hour)
                Column(
                    Modifier.width(66.dp).clickable(role = Role.Button, onClickLabel = "查看逐小时天气曲线", onClick = onClick),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(hourLabel(hour.timeMillis, timezone), color = Muted, fontSize = 12.sp)
                    WeatherGlyph(condition, Sky, Modifier.padding(vertical = 10.dp).size(27.dp))
                    Text("${hour.temperature}°", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

// ========================================================================
// 4. 首页多日温度曲线与日期筛选
// ========================================================================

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

// ========================================================================
// 5. 绘制小时温度曲线、点击和拖动读数
// ========================================================================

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

// ========================================================================
// 6. 温度比例与贝塞尔曲线路径
// ========================================================================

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

// ========================================================================
// 7. 筛选未来 24 小时的原始预报
// ========================================================================

internal const val FORECAST_HOUR_MS = 3_600_000L

/**
 * 筛出当前快照时间到 24 小时后的原始预报：过滤无温度记录、按时间排序、移除重复时刻。
 * 温度和天气代码始终来自同一条 HourlyDetail，供首页和趋势页保持一致。
 */
internal fun WeatherSnapshot.nextHourlyForecast(): List<HourlyDetail> {
    val start = maxOf(fetchedAt, current?.observedAt ?: fetchedAt)
    val end = start + 24 * FORECAST_HOUR_MS
    return hourly.filter { it.timeMillis in start..end && it.temperatureC?.isFinite() == true }
        .sortedBy { it.timeMillis }
        .distinctBy { it.timeMillis }
}

// ========================================================================
// 8. 为温差等计算对齐小时数据
// ========================================================================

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

// ========================================================================
// 9. 转换每日预报的日期和温度范围
// ========================================================================

/** 按城市时区将每日预报转换成首页日期、天气和温度范围，缺失值原样保留。 */
object DailyForecastMapper {
    fun daySummaries(daily: List<DailyForecast>, timezone: String, nowMillis: Long): List<DaySummary> {
        val zone = runCatching { ZoneId.of(timezone) }.getOrDefault(ZoneId.systemDefault())
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        return daily.map { day ->
            DaySummary(
                date = day.date,
                label = dayLabel(day.date, today),
                condition = day.conditionText ?: "未知天气",
                minC = day.minC,
                maxC = day.maxC,
            )
        }
    }

    private fun dayLabel(isoDate: String, today: LocalDate): String {
        val date = runCatching { LocalDate.parse(isoDate) }.getOrNull() ?: return isoDate
        return when (date) {
            today -> "今天"
            today.plusDays(1) -> "明天"
            else -> date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.CHINA)
        }
    }
}
