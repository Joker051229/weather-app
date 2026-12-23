package com.example.weather_app.feature

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.weather_app.R
import com.example.weather_app.model.AdviceBundle
import com.example.weather_app.model.DaySummary
import com.example.weather_app.ui.common.Ink
import com.example.weather_app.ui.common.Muted
import com.example.weather_app.ui.common.Sky
import com.example.weather_app.ui.common.WeatherGlyph
import com.example.weather_app.ui.common.conditionAt
import com.example.weather_app.ui.common.daySectionTitle
import com.example.weather_app.ui.common.formatIn
import com.example.weather_app.ui.common.temperatureRange
import com.example.weather_app.ui.common.valueOrDash
import com.example.weather_app.ui.common.windSpeedHint

/**
 * 天气首页：本功能的页面、处理和数据实现集中在本文件。
 * 讲解顺序：HomeScreen() → WeatherScreen() → CurrentWeather() → WeatherLandscape()。
 * 公共数据结构在 model/，页面切换在 ui/WeatherApp.kt；服务端仍独立运行。
 */

// ========================================================================
// 1. 首页入口与加载、失败、空城市、正常状态
// ========================================================================

/**
 * 天气首页：负责加载、失败、空城市和正常天气四种页面状态。
 * 收到 HomeViewData 后组合各功能组件；点击行为通过回调交给 WeatherApp 导航。
 */
@Composable
internal fun HomeScreen(
    advice: AdviceBundle?,
    adviceLoading: Boolean,
    onAdviceRetry: () -> Unit,
    onOpenDay: (DaySummary) -> Unit,
    weatherUi: WeatherUiState,
    hasCities: Boolean,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onOpenCities: () -> Unit,
    onOpenTrend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 优先显示已有天气；只有确实没有数据时，才显示加载、失败或添加城市提示。
    val home = weatherUi.home
    when {
        home != null -> WeatherScreen(
            home = home,
            advice = advice,
            adviceLoading = adviceLoading,
            onAdviceRetry = onAdviceRetry,
            onOpenDay = onOpenDay,
            refreshing = weatherUi.refreshing,
            staleMessage = weatherUi.error
                ?: if (home.freshness == com.example.weather_app.model.Freshness.STALE) {
                    "当前显示缓存天气，更新时间 ${home.updatedLabel}"
                } else if (home.localSaveFailed) {
                    "天气已显示，但本次未能保存到本地"
                } else null,
            hint = weatherUi.hint,
            onRefresh = onRefresh,
            onOpenCities = onOpenCities,
            onOpenTrend = onOpenTrend,
            modifier = modifier.fillMaxSize(),
        )

        weatherUi.phase == WeatherPhase.LOADING -> Column(
            modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("正在获取实时天气…", color = Muted, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            Text("首次加载需要网络连接", color = Muted, fontSize = 12.sp)
        }

        weatherUi.phase == WeatherPhase.ERROR -> Column(
            modifier.fillMaxSize().padding(horizontal = 28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("天气获取失败", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Text(weatherUi.error ?: "未知错误", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(18.dp))
            if (weatherUi.errorRetryable) {
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = Sky),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("重试") }
            }
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = onOpenCities) { Text("去城市管理", color = Sky) }
        }

        !hasCities -> Column(
            modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("添加一座城市，开始查看天气", color = Muted)
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onOpenCities,
                colors = ButtonDefaults.buttonColors(containerColor = Sky),
                shape = RoundedCornerShape(14.dp),
            ) { Text("添加城市") }
        }

        else -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("正在恢复城市数据…", color = Muted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun WeatherScreen(
    home: HomeViewData,
    advice: AdviceBundle?,
    adviceLoading: Boolean,
    onAdviceRetry: () -> Unit,
    onOpenDay: (DaySummary) -> Unit,
    refreshing: Boolean,
    staleMessage: String?,
    hint: String?,
    onRefresh: () -> Unit,
    onOpenCities: () -> Unit,
    onOpenTrend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 首页按顺序组合实时天气、逐小时预报、多日预报和智能生活建议。
    LazyColumn(modifier.fillMaxSize()) {
        item {
            CurrentWeather(home, refreshing, onOpenCities, onRefresh, onOpenDay)
        }
        item {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpenTrend).padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("逐小时", color = Ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                        Text("查看未来 24 小时的整点预报", color = Muted, fontSize = 12.sp)
                    }
                    Text("›", color = Sky, fontSize = 28.sp)
                }
                if (home.hourly.size > 1) {
                    HourlyForecast(
                        forecast = home.hourly,
                        timezone = home.timezone,
                        conditionOf = { hour -> conditionAt(home, hour) },
                        onClick = onOpenTrend,
                    )
                } else {
                    Text("该城市逐小时预报覆盖不足，趋势暂不可用", color = Muted, fontSize = 12.sp)
                }
                Text(
                    daySectionTitle(home.days),
                    color = Ink,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (home.days.isEmpty()) {
                    Text("暂无多日预报", color = Muted, fontSize = 12.sp)
                } else {
                    DailyForecast(home, onOpenDay)
                }
                TravelAdviceCard(advice, adviceLoading, onAdviceRetry)
                SourceFooter(staleMessage, hint)
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

@Composable
private fun SourceFooter(staleMessage: String?, hint: String?) {
    Column {
        staleMessage?.let {
            Text(it, color = Color(0xFFC1502E), fontSize = 12.sp)
        }
        hint?.let {
            Text(it, color = Sky, fontSize = 12.sp)
        }
    }
}

// ========================================================================
// 2. 实时天气卡片与城市、刷新、每日详情入口
// ========================================================================

/**
 * 实时天气展示：城市、当前温度、体感、湿度、风力、气压和近日摘要。
 * 天气背景交给 WeatherLandscape；点击刷新、城市管理或日期时调用外部回调。
 */
@Composable
internal fun CurrentWeather(
    home: HomeViewData,
    refreshing: Boolean,
    onOpenCities: () -> Unit,
    onRefresh: () -> Unit,
    onOpenDay: (DaySummary) -> Unit,
) {
    Box(
        Modifier.fillMaxWidth().height(610.dp),
    ) {
        WeatherLandscape(home.condition, home.isDay, Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 34.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(
                        home.cityName + (home.adminHint?.let { "  ·  $it" } ?: ""),
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        "${formatIn(System.currentTimeMillis(), home.timezone, "M月d日")}  ·  今日",
                        color = Color.White.copy(alpha = .88f),
                        fontSize = 12.sp,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (refreshing) {
                        Text("刷新中…", color = Color.White.copy(alpha = .9f), fontSize = 12.sp)
                        Spacer(Modifier.width(6.dp))
                    }
                    IconButton(onClick = onRefresh) { Text("⟳", color = Color.White, fontSize = 21.sp) }
                    IconButton(onClick = onOpenCities) { Icon(painterResource(R.drawable.ic_cities), contentDescription = "管理城市", tint = Color.White) }
                }
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    home.temperatureC?.toString() ?: "暂无",
                    color = Color.White,
                    fontSize = if (home.temperatureC != null) 82.sp else 40.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = if (home.temperatureC != null) (-4).sp else 0.sp,
                )
                if (home.temperatureC != null) {
                    Text("°", color = Color.White, fontSize = 47.sp, fontWeight = FontWeight.Light)
                }
                Spacer(Modifier.width(12.dp))
                Text(home.condition, color = Color.White, fontSize = 15.sp)
            }
            Spacer(Modifier.weight(1f))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = .88f)),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Detail("体感温度", home.feelsLikeC.valueOrDash("°"), "当前")
                        Detail("湿度", home.humidityPercent.valueOrDash("%"), "相对湿度")
                        Detail("风力", home.windLevel?.let { "$it 级" } ?: "暂无", windSpeedHint(home.windSpeedMps))
                        Detail("气压", home.pressureHpa.valueOrDash(""), "地面气压 hPa")
                    }
                    Spacer(Modifier.height(4.dp))
                    androidx.compose.material3.HorizontalDivider(color = Ink.copy(alpha = .1f))
                    Spacer(Modifier.height(8.dp))
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        home.days.take(3).forEach { day ->
                            Column(Modifier.clip(RoundedCornerShape(10.dp)).clickable { onOpenDay(day) }.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(day.label, color = Ink, fontSize = 11.sp)
                                WeatherGlyph(day.condition, Sky, Modifier.size(22.dp))
                                Text(temperatureRange(day.minC, day.maxC), color = Ink, fontSize = 11.sp)
                            }
                        }
                        if (home.days.isEmpty()) {
                            Text("暂无多日预报", color = Muted, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Detail(label: String, value: String, hint: String) {
    Column {
        Text(label, color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(5.dp))
        Text(value, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(hint, color = Muted, fontSize = 11.sp)
    }
}

// ========================================================================
// 3. 随天气和昼夜变化的背景插画
// ========================================================================

/**
 * 首页天气插画：按晴、阴、雨、雪和雷雨切换背景配色与绘制元素。
 * 这是一层纯 Canvas 装饰，数据来自实时天气，不单独访问接口。
 */
@Composable
internal fun WeatherLandscape(condition: String, isDay: Boolean?, modifier: Modifier = Modifier) {
    // 先判断天气类型，再选择天空渐变、云层和降水元素。
    val isRain = condition.contains("雨")
    val isSnow = condition.contains("雪")
    val isThunder = condition.contains("雷")
    val isCloudy = condition.contains("云") || condition.contains("阴") || isRain || isSnow || isThunder
    val skyColors = when {
        isThunder -> listOf(Color(0xFF344458), Color(0xFF718492), Color(0xFFC8D5D6))
        isRain -> listOf(Color(0xFF52718E), Color(0xFFA8C0CD), Color(0xFFD6E2E3))
        isSnow -> listOf(Color(0xFF76AFCB), Color(0xFFCAE3EC), Color(0xFFEEF7F5))
        condition.contains("阴") -> listOf(Color(0xFF769EAE), Color(0xFFB8D2D7), Color(0xFFDFECE8))
        isCloudy -> listOf(Color(0xFF198AC0), Color(0xFF8DD0DE), Color(0xFFD8ECE2))
        else -> listOf(Color(0xFF1388D7), Color(0xFF86D8F2), Color(0xFFE2F6F3))
    }
    Canvas(modifier.background(Brush.verticalGradient(skyColors))) {
        val w = size.width
        val h = size.height
        if (isDay != false && (!isCloudy || condition.contains("晴"))) {
            val sun = androidx.compose.ui.geometry.Offset(w * 0.8f, h * 0.29f)
            drawCircle(Color(0x33FFFFFF), radius = w * 0.32f, center = sun)
            drawCircle(Color(0xFFFFD67B), radius = w * 0.075f, center = sun)
            repeat(12) { index ->
                val angle = Math.toRadians(index * 30.0)
                val dx = kotlin.math.cos(angle).toFloat()
                val dy = kotlin.math.sin(angle).toFloat()
                drawLine(Color(0xFFFFE7A9), androidx.compose.ui.geometry.Offset(sun.x + dx * w * .09f, sun.y + dy * w * .09f), androidx.compose.ui.geometry.Offset(sun.x + dx * w * .12f, sun.y + dy * w * .12f), 2.dp.toPx())
            }
        }
        fun cloud(x: Float, y: Float, scale: Float, color: Color) {
            val left = w * x
            val top = h * y
            val puff = 18.dp.toPx() * scale
            drawCircle(color, radius = puff, center = androidx.compose.ui.geometry.Offset(left, top))
            drawCircle(color, radius = puff * 1.2f, center = androidx.compose.ui.geometry.Offset(left + puff * 1.15f, top + puff * .38f))
            drawCircle(color, radius = puff * .9f, center = androidx.compose.ui.geometry.Offset(left + puff * 2.35f, top + puff * .08f))
            drawRect(color, androidx.compose.ui.geometry.Offset(left - puff, top + puff * .28f), androidx.compose.ui.geometry.Size(puff * 3.8f, puff * .75f))
        }
        val cloudColor = when {
            isThunder -> Color(0xFF667787)
            isRain -> Color(0xFFDCE6E8)
            isSnow -> Color(0xFFF4FBFF)
            condition.contains("阴") -> Color(0xFFE9F0EF)
            else -> Color(0xDDF8FFFF)
        }
        val cloudPositions = if (isCloudy) listOf(.12f, .53f, .78f) else listOf(.08f, .48f, .88f)
        cloudPositions.forEachIndexed { index, x ->
            cloud(x, .53f + (index % 2) * .045f, if (isCloudy) 1.25f else 1f, cloudColor)
        }
        // 阵雨与雷雨都绘制雨滴，确保背景和天气状态一致。
        if (isRain || isThunder) {
            repeat(22) { index ->
                val x = w * ((index * 47 % 100) / 100f)
                val y = h * (.43f + (index * 29 % 14) / 100f)
                drawLine(Color(0xDDEAF6FF), androidx.compose.ui.geometry.Offset(x, y), androidx.compose.ui.geometry.Offset(x - 6.dp.toPx(), y + 28.dp.toPx()), 2.dp.toPx())
            }
        }
        if (isSnow) {
            repeat(24) { index ->
                val x = w * ((index * 37 % 100) / 100f)
                val y = h * (.59f + (index * 17 % 35) / 100f)
                drawCircle(Color.White, radius = if (index % 3 == 0) 2.5.dp.toPx() else 1.7.dp.toPx(), center = androidx.compose.ui.geometry.Offset(x, y))
            }
        }
        if (isThunder) {
            val lightning = Path().apply {
                moveTo(w * .69f, h * .60f)
                lineTo(w * .62f, h * .69f)
                lineTo(w * .68f, h * .69f)
                lineTo(w * .63f, h * .76f)
                lineTo(w * .76f, h * .66f)
                lineTo(w * .70f, h * .66f)
                close()
            }
            drawPath(lightning, Color(0xFFFFE596))
        }
        fun ridge(points: List<Pair<Float, Float>>, color: Color) {
            val path = Path().apply {
                moveTo(0f, h)
                points.forEach { (x, y) -> lineTo(w * x, h * y) }
                lineTo(w, h)
                close()
            }
            drawPath(path, color, style = Fill)
        }
        val hills = when {
            isSnow -> listOf(Color(0xFFB7D8D7), Color(0xFF84B9B8), Color(0xFF588F91))
            isThunder -> listOf(Color(0xFF647D79), Color(0xFF476762), Color(0xFF334F4D))
            isRain -> listOf(Color(0xFF78AD9C), Color(0xFF538E80), Color(0xFF397668))
            else -> listOf(Color(0xFF48B58B), Color(0xFF218D73), Color(0xFF087F70))
        }
        ridge(listOf(0f to .70f, .12f to .64f, .28f to .70f, .45f to .59f, .62f to .68f, .82f to .61f), hills[0])
        ridge(listOf(0f to .77f, .2f to .69f, .39f to .75f, .58f to .65f, .77f to .72f, 1f to .63f), hills[1])
        ridge(listOf(0f to .87f, .15f to .79f, .33f to .86f, .52f to .77f, .75f to .83f, 1f to .74f), hills[2])
        val windmillX = w * .24f
        val windmillY = h * .76f
        val tower = Path().apply {
            moveTo(windmillX - 12.dp.toPx(), windmillY + 60.dp.toPx())
            lineTo(windmillX - 7.dp.toPx(), windmillY)
            lineTo(windmillX + 7.dp.toPx(), windmillY)
            lineTo(windmillX + 12.dp.toPx(), windmillY + 60.dp.toPx())
            close()
        }
        drawPath(tower, Color(0xFFF3E5BD))
        drawCircle(Color(0xFF8E6345), radius = 5.dp.toPx(), center = androidx.compose.ui.geometry.Offset(windmillX, windmillY))
        repeat(4) { blade ->
            val angle = Math.toRadians(blade * 90.0)
            val dx = kotlin.math.cos(angle).toFloat()
            val dy = kotlin.math.sin(angle).toFloat()
            val center = androidx.compose.ui.geometry.Offset(windmillX, windmillY)
            val tip = androidx.compose.ui.geometry.Offset(windmillX + dx * 39.dp.toPx(), windmillY + dy * 39.dp.toPx())
            drawLine(Color(0xFF77543F), center, tip, 2.dp.toPx())
            val bladeCenter = androidx.compose.ui.geometry.Offset(windmillX + dx * 34.dp.toPx(), windmillY + dy * 34.dp.toPx())
            val px = -dy * 10.dp.toPx()
            val py = dx * 10.dp.toPx()
            drawLine(Color(0xFFF2E5C1), androidx.compose.ui.geometry.Offset(bladeCenter.x - px, bladeCenter.y - py), androidx.compose.ui.geometry.Offset(bladeCenter.x + px, bladeCenter.y + py), 4.dp.toPx())
        }
    }
}
