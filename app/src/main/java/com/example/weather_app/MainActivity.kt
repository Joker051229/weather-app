package com.example.weather_app

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.weather_app.core.AppResult
import com.example.weather_app.data.repo.CityRepository
import com.example.weather_app.model.CityRef
import com.example.weather_app.model.DaySummary
import com.example.weather_app.model.ForecastViewData
import com.example.weather_app.model.HourRange
import com.example.weather_app.ui.AppContainer
import com.example.weather_app.ui.CityUiState
import com.example.weather_app.ui.HomeViewData
import com.example.weather_app.ui.WeatherAppState
import com.example.weather_app.ui.WeatherPhase
import com.example.weather_app.ui.WeatherUiState
import kotlin.math.roundToInt

private val Ink = Color(0xFF142A4F)
private val Muted = Color(0xFF8996AA)
private val Sky = Color(0xFF527DEB)
private val Paper = Color(0xFFF4F7FC)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppContainer.initialize(applicationContext)
        window.statusBarColor = android.graphics.Color.rgb(19, 136, 215)
        setContent { WeatherApp() }
    }
}

@Composable
private fun WeatherApp() {
    val scope = rememberCoroutineScope()
    // 进程级装配：配置变化（转屏）不会丢掉内存态城市与缓存。
    val graph = remember { AppContainer.graph }
    val state = remember { WeatherAppState(graph, scope) }

    var showCities by remember { mutableStateOf(false) }
    var showTrend by remember { mutableStateOf(false) }
    var showImages by remember { mutableStateOf(false) }
    var showLocalData by remember { mutableStateOf(false) }
    val context=LocalContext.current
    fun navigate(page:String) {
        showCities=page=="cities";showImages=page=="images";showLocalData=page=="local";showTrend=false
    }

    androidx.compose.runtime.LaunchedEffect(Unit) { state.start() }
    BackHandler(enabled = showCities || showTrend || showImages || showLocalData) {
        navigate("weather")
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Sky, background = Paper, surface = Color.White)) {
        Scaffold(
            containerColor = Paper,
            bottomBar = {
                run {
                    NavigationBar(containerColor = Color.White) {
                        NavigationBarItem(
                            selected = !showCities && !showImages && !showLocalData,
                            onClick = { navigate("weather") },
                            icon = { Text("☼", fontSize = 20.sp) },
                            label = { Text("天气") },
                        )
                        NavigationBarItem(
                            selected = showCities,
                            onClick = { navigate("cities") },
                            icon = { Text("⌖", fontSize = 20.sp) },
                            label = { Text("城市") },
                        )
                        NavigationBarItem(selected=showImages,onClick={navigate("images")},icon={Text("▧")},label={Text("实景")})
                        NavigationBarItem(selected=showLocalData,onClick={navigate("local")},icon={Text("◷")},label={Text("本地数据")})
                    }
                }
            },
        ) { inset ->
            when {
                showImages -> com.example.weather_app.ui.ImageShareScreen(
                    graph,state.cityUi.cities.firstOrNull{it.id==state.cityUi.currentId},
                    onOpenCities={navigate("cities")},modifier=Modifier.padding(inset))
                showLocalData -> com.example.weather_app.ui.LocalDataScreen(graph,onRecall={city->scope.launch {
                    when(val result=graph.cityRepository.addCity(city)) {
                        is AppResult.Success -> {graph.cityRepository.selectCity(city.id);navigate("weather")}
                        is AppResult.Failure -> android.widget.Toast.makeText(context,result.error.defaultMessage,android.widget.Toast.LENGTH_SHORT).show()
                    }
                }},modifier=Modifier.padding(inset))
                showCities -> CityScreen(
                    cityUi = state.cityUi,
                    onQueryChange = state::search,
                    onAdd = state::addCity,
                    onSelect = { cityId -> showCities = false; state.selectCity(cityId) },
                    onRemove = state::removeCity,
                    onClearMessage = state::clearMessage,
                    modifier = Modifier.padding(inset),
                )

                showTrend -> {
                    // 趋势数据统一由 Repository 计算（唯一判定口径），页面不再自行重算。
                    val forecastResult = state.forecast(state.selectedRange)
                    TrendScreen(
                        home = state.weatherUi.home,
                        forecast = (forecastResult as? AppResult.Success)?.value,
                        unavailableReason = (forecastResult as? AppResult.Failure)
                            ?.let { it.detail ?: it.error.defaultMessage },
                        selectedRange = state.selectedRange,
                        onRangeChange = state::setRange,
                        onBack = { showTrend = false },
                        modifier = Modifier.padding(inset),
                    )
                }

                else -> HomeScreen(
                    weatherUi = state.weatherUi,
                    hasCities = state.cityUi.cities.isNotEmpty(),
                    onRefresh = state::refresh,
                    onRetry = state::retry,
                    onOpenCities = { showCities = true },
                    onOpenTrend = { showTrend = true },
                    modifier = Modifier.padding(inset),
                )
            }
        }
    }
}

@Composable
private fun HomeScreen(
    weatherUi: WeatherUiState,
    hasCities: Boolean,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onOpenCities: () -> Unit,
    onOpenTrend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val home = weatherUi.home
    when {
        home != null -> WeatherScreen(
            home = home,
            refreshing = weatherUi.refreshing,
            staleMessage = weatherUi.error,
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
    refreshing: Boolean,
    staleMessage: String?,
    hint: String?,
    onRefresh: () -> Unit,
    onOpenCities: () -> Unit,
    onOpenTrend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier.fillMaxSize()) {
        item {
            CurrentWeather(home, refreshing, onOpenCities, onRefresh)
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
                        Text("查看从现在到 24 小时后的温度变化", color = Muted, fontSize = 12.sp)
                    }
                    Text("›", color = Sky, fontSize = 28.sp)
                }
                if (home.hourly.size > 1) {
                    HourlyForecast(
                        forecast = home.hourly.take(8),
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
                    DailyForecast(home.days)
                }
                SourceFooter(home, staleMessage, hint)
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

@Composable
private fun SourceFooter(home: HomeViewData, staleMessage: String?, hint: String?) {
    Column {
        Text(
            "数据来源：${home.source} · 更新于 ${home.updatedLabel}" +
                if (home.freshness == com.example.weather_app.model.Freshness.STALE) "（缓存数据）" else "",
            color = Muted,
            fontSize = 12.sp,
        )
        home.derivedNote?.let {
            Text(it, color = Muted, fontSize = 12.sp)
        }
        staleMessage?.let {
            Text(it, color = Color(0xFFC1502E), fontSize = 12.sp)
        }
        hint?.let {
            Text(it, color = Sky, fontSize = 12.sp)
        }
    }
}

/** 日预报标题：按实际返回天数显示（FR-009：只有 3 天就写「未来3天」，不硬编码五天）。 */
private fun daySectionTitle(days: List<DaySummary>): String =
    if (days.isEmpty()) "多日预报" else "未来${days.size}天"

@Composable
private fun CurrentWeather(
    home: HomeViewData,
    refreshing: Boolean,
    onOpenCities: () -> Unit,
    onRefresh: () -> Unit,
) {
    val condition = home.condition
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
    Box(
        Modifier.fillMaxWidth().height(610.dp).background(Brush.verticalGradient(skyColors)),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (!isCloudy || condition.contains("晴")) {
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
                        "${java.time.LocalDate.now().monthValue}月${java.time.LocalDate.now().dayOfMonth}日  ·  今日",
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
                    IconButton(onClick = onOpenCities) { Text("☰", color = Color.White, fontSize = 23.sp) }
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
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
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

@Composable
private fun WeatherGlyph(condition: String, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val center = androidx.compose.ui.geometry.Offset(size.width * .5f, size.height * .42f)
        val radius = size.minDimension * .17f
        val isRain = condition.contains("雨")
        val isSnow = condition.contains("雪")
        val isCloudy = condition.contains("云") || condition.contains("阴") || isRain || isSnow
        val sunColor = if (isRain || isSnow) tint else Color(0xFFF6C95D)
        if (!isCloudy || condition.contains("晴")) {
            drawCircle(sunColor, radius = radius, center = center)
            repeat(8) { index ->
                val angle = Math.toRadians(index * 45.0)
                val dx = kotlin.math.cos(angle).toFloat()
                val dy = kotlin.math.sin(angle).toFloat()
                drawLine(sunColor, androidx.compose.ui.geometry.Offset(center.x + dx * radius * 1.45f, center.y + dy * radius * 1.45f), androidx.compose.ui.geometry.Offset(center.x + dx * radius * 1.95f, center.y + dy * radius * 1.95f), 1.5.dp.toPx())
            }
        }
        if (isCloudy) {
            val cloud = Path().apply {
                moveTo(size.width * .22f, size.height * .71f)
                cubicTo(size.width * .12f, size.height * .71f, size.width * .13f, size.height * .50f, size.width * .32f, size.height * .51f)
                cubicTo(size.width * .36f, size.height * .30f, size.width * .68f, size.height * .33f, size.width * .70f, size.height * .53f)
                cubicTo(size.width * .92f, size.height * .48f, size.width * .96f, size.height * .72f, size.width * .77f, size.height * .73f)
                close()
            }
            drawPath(cloud, Color.White)
            if (isRain) repeat(3) { index ->
                val x = size.width * (.35f + index * .15f)
                drawLine(tint, androidx.compose.ui.geometry.Offset(x, size.height * .77f), androidx.compose.ui.geometry.Offset(x - 2.dp.toPx(), size.height * .9f), 1.5.dp.toPx())
            }
            if (isSnow) repeat(3) { index ->
                val x = size.width * (.35f + index * .15f)
                drawCircle(Color.White, radius = 1.5.dp.toPx(), center = androidx.compose.ui.geometry.Offset(x, size.height * (.8f + index * .04f)))
            }
        }
    }
}

@Composable
private fun HourlyForecast(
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

@Composable
private fun TrendScreen(
    home: HomeViewData?,
    forecast: ForecastViewData?,
    unavailableReason: String?,
    selectedRange: HourRange,
    onRangeChange: (HourRange) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ 返回", color = Sky, fontSize = 16.sp) }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("24小时温度趋势", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "${home?.cityName ?: "当前城市"} · 从现在到 24 小时后",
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
                        unavailableReason ?: "该城市的逐小时预报覆盖不足，无法生成 0—24 小时的 25 个点。",
                        color = Muted,
                        fontSize = 12.sp,
                    )
                }
            }
            return@Column
        }

        RangeChips(selected = selectedRange, onSelect = onRangeChange)
        Spacer(Modifier.height(10.dp))
        TemperatureTrendChart(forecast.rangePoints)
        if (forecast.derived) {
            Text("温度曲线按小时对齐估算", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "逐小时预报 · ${forecast.range.label}",
            color = Ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(forecast.rangePoints.size) { index ->
                val hour = forecast.rangePoints[index]
                val absoluteIndex = forecast.allPoints.indexOfFirst { it.timeMillis == hour.timeMillis }
                val previous = forecast.allPoints.getOrNull(absoluteIndex - 1)?.temperature ?: hour.temperature
                val change = hour.temperature - previous
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        dateTimeLabel(hour.timeMillis, forecast.timezone),
                        color = if (absoluteIndex == 0) Sky else Ink,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        when (absoluteIndex) {
                            0 -> "现在"
                            24 -> "+24小时"
                            else -> "预报"
                        },
                        color = Muted,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.width(18.dp))
                    Text("${hour.temperature}°", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(16.dp))
                    Text(
                        if (absoluteIndex == 0 || change == 0) "—" else "%+d°".format(change),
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

@Composable
private fun RangeChips(selected: HourRange, onSelect: (HourRange) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        HourRange.entries.forEach { range ->
            val active = range == selected
            Box(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (active) Sky else Color.White)
                    .clickable { onSelect(range) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(range.label, color = if (active) Color.White else Ink, fontSize = 13.sp)
            }
        }
    }
}

/** 目标小时对应的原生天气状态：不插值类别，按最近的原生小时记录取。 */
private fun conditionAt(home: HomeViewData, hour: HourlyWeather): String {
    val nearest = home.hourlyConditions.minByOrNull { kotlin.math.abs(it.key - hour.timeMillis) }
        ?: return home.condition
    return if (kotlin.math.abs(nearest.key - hour.timeMillis) <= 1_800_000L) nearest.value else home.condition
}

private fun Int?.valueOrDash(unit: String = ""): String = this?.let { "$it$unit" } ?: "暂无"

/** FR-002：风速（m/s）与风力级必须分开呈现，不能只给级数。 */
private fun windSpeedHint(windSpeedMps: Double?): String =
    windSpeedMps?.let { "%.1f m/s".format(it) } ?: "风速暂无"

/** 按城市时区格式化（FR-010），不依赖设备时区。 */
private fun formatIn(millis: Long, timezone: String, pattern: String): String {
    val zone = runCatching { java.time.ZoneId.of(timezone) }.getOrDefault(java.time.ZoneId.systemDefault())
    return java.time.Instant.ofEpochMilli(millis).atZone(zone)
        .format(java.time.format.DateTimeFormatter.ofPattern(pattern))
}

private fun hourLabel(millis: Long, timezone: String): String = formatIn(millis, timezone, "HH:mm")

private fun dateTimeLabel(millis: Long, timezone: String): String = formatIn(millis, timezone, "M月d日 HH:mm")

private fun temperatureRange(minC: Double?, maxC: Double?): String {
    val low = minC?.let { "${it.roundToInt()}°" } ?: "—"
    val high = maxC?.let { "${it.roundToInt()}°" } ?: "—"
    return "$low / $high"
}

@Composable
private fun TemperatureTrendChart(forecast: List<HourlyWeather>) {
    val values = forecast.map { it.temperature }
    val low = values.minOrNull() ?: 0
    val high = values.maxOrNull() ?: 0
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                Column {
                    Text("气温变化", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("每小时预报 · 摄氏度", color = Muted, fontSize = 12.sp)
                }
                Text("${low}°  —  ${high}°", color = Sky, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth()) {
            Column(Modifier.height(190.dp).padding(vertical = 8.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text("${high}°", color = Muted, fontSize = 12.sp)
                Text("%.1f°".format((high.toDouble() + low) / 2), color = Muted, fontSize = 12.sp)
                Text("${low}°", color = Muted, fontSize = 12.sp)
            }
            Spacer(Modifier.width(8.dp))
            Canvas(Modifier.weight(1f).height(190.dp).semantics {
                contentDescription = "从现在到24小时后的气温曲线，最低${low}摄氏度，最高${high}摄氏度，详细值见下方逐小时预报"
            }) {
                if (values.size > 1) {
                    val padding = 12.dp.toPx()
                    val chartHeight = size.height - padding * 2
                    val range = (high - low).coerceAtLeast(1)
                    repeat(4) { index ->
                        val y = padding + chartHeight * index / 3f
                        drawLine(Color(0xFFE9EEF7), androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 1.dp.toPx())
                    }
                    val points = values.mapIndexed { index, value ->
                        androidx.compose.ui.geometry.Offset(
                            x = size.width * index / values.lastIndex,
                            y = if (high == low) size.height / 2f else padding + chartHeight * (high - value).toFloat() / range,
                        )
                    }
                    val line = Path().apply {
                        moveTo(points.first().x, points.first().y)
                        points.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    drawPath(line, Sky, style = Stroke(width = 3.dp.toPx()))
                    points.forEachIndexed { index, point ->
                        if (index % 3 == 0 || index == points.lastIndex) {
                            drawCircle(Color.White, 5.dp.toPx(), point)
                            drawCircle(Sky, 4.dp.toPx(), point)
                        }
                    }
                }
            }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("现在", "+6小时", "+12小时", "+18小时", "+24小时").forEach {
                    Text(it, color = Muted, fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
private fun DailyForecast(forecast: List<DaySummary>) {
    Column {
        forecast.forEach { day ->
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(day.label, color = Ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
                WeatherGlyph(day.condition, if (day.condition.contains("雨")) Sky else Color(0xFFE9AE39), Modifier.size(22.dp))
                Text(day.condition, color = Muted, fontSize = 13.sp, modifier = Modifier.width(70.dp).padding(start = 8.dp))
                Text(temperatureRange(day.minC, day.maxC), color = Ink, fontSize = 13.sp)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CityScreen(
    cityUi: CityUiState,
    onQueryChange: (String) -> Unit,
    onAdd: (CityRef) -> Unit,
    onSelect: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 22.dp)) {
        item {
            Text("城市管理", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "输入城市名，从真实候选里添加；同名城市可分别添加",
                color = Muted,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 5.dp, bottom = 16.dp),
            )
            OutlinedTextField(
                value = cityUi.query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                placeholder = { Text("输入城市名称，例如 杭州") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
            cityUi.message?.let { message ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(message, color = Sky, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClearMessage) { Text("知道了", color = Muted, fontSize = 12.sp) }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        if (cityUi.query.isNotBlank()) {
            item {
                Text(
                    when {
                        cityUi.searching -> "搜索中…"
                        cityUi.searchError != null -> cityUi.searchError
                        cityUi.candidates.isEmpty() -> "没有匹配的城市，换个关键词试试"
                        else -> "搜索结果 · ${cityUi.candidates.size}"
                    },
                    color = if (cityUi.searchError != null) Color(0xFFC1502E) else Muted,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(8.dp))
            }
            items(cityUi.candidates, key = { it.id }) { candidate ->
                val saved = candidate.id in cityUi.savedIds
                Row(
                    Modifier.fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .background(Color.White, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(candidate.displayLabel, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "%.3f, %.3f · %s".format(candidate.latitude, candidate.longitude, candidate.timezone),
                            color = Muted,
                            fontSize = 11.sp,
                        )
                    }
                    TextButton(onClick = { if (!saved) onAdd(candidate) }, enabled = !saved) {
                        Text(if (saved) "已添加" else "添加", color = if (saved) Muted else Sky)
                    }
                }
            }
            item { Spacer(Modifier.height(18.dp)) }
        }

        item {
            Text("我的城市 · ${cityUi.cities.size}/${CityRepository.MAX_CITIES}", color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
        }

        items(cityUi.cities, key = { it.id }) { city ->
            val isCurrent = city.id == cityUi.currentId
            Row(
                Modifier.fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .background(Color.White, RoundedCornerShape(18.dp))
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f).clickable { onSelect(city.id) }, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).clip(CircleShape).background(Color(0xFFEAF0FF)), contentAlignment = Alignment.Center) {
                        Text(city.name.take(1), color = Sky, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(city.name + if (isCurrent) "  ·  当前" else "", color = Ink, fontWeight = FontWeight.SemiBold)
                        Text(
                            cityUi.summaries[city.id] ?: city.displayLabel,
                            color = Muted,
                            fontSize = 12.sp,
                        )
                    }
                }
                TextButton(onClick = { onRemove(city.id) }) { Text("删除", color = Muted) }
            }
        }

        if (cityUi.cities.isEmpty()) {
            item { Text("还没有添加城市，先在上方搜索并添加", color = Muted, modifier = Modifier.padding(vertical = 24.dp)) }
        }

        item {
            Spacer(Modifier.height(12.dp))
            Text("城市与当前选择已保存在此设备，重启后可恢复", color = Muted, fontSize = 12.sp)
        }
    }
}

