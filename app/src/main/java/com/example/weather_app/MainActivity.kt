package com.example.weather_app

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.Switch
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

private fun weatherDetailColors(condition: String): Pair<Color, Color> = when {
    condition.contains("雷") -> Color(0xFFE8EBF3) to Color(0xFF626F91)
    condition.contains("雪") -> Color(0xFFE7F4F6) to Color(0xFF3F8296)
    condition.contains("雨") -> Color(0xFFE6EFF3) to Color(0xFF527F98)
    condition.contains("阴") -> Color(0xFFEDF1F3) to Color(0xFF6B8590)
    else -> Color(0xFFEAF0FD) to Sky
}

data class TravelAdviceTip(val category: String, val message: String)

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
    var selectedDay by remember { mutableStateOf<DaySummary?>(null) }
    val context=LocalContext.current
    fun navigate(page:String) {
        showCities=page=="cities";showImages=page=="images";showLocalData=page=="local";showTrend=false
        selectedDay = null
    }

    var advice by remember { mutableStateOf<com.example.weather_app.model.AdviceBundle?>(null) }
    var adviceScene by remember { mutableStateOf(com.example.weather_app.model.AdviceScene.GENERAL) }
    var adviceRequest by remember { mutableStateOf(0) }
    var adviceLoading by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(state.snapshot, adviceScene, adviceRequest) {
        advice = null
        adviceLoading = false
        state.snapshot?.let { snapshot ->
            adviceLoading = true
            val current = snapshot.current
            val today = java.time.Instant.ofEpochMilli(snapshot.fetchedAt)
                .atZone(java.time.ZoneId.of(snapshot.city.timezone)).toLocalDate().toString()
            val daily = snapshot.daily.firstOrNull { it.date == today }
            val result = graph.adviceRepository.getAdvice(com.example.weather_app.model.AdviceInput(
                cityId = snapshot.city.id, snapshotId = snapshot.snapshotId, source = snapshot.source,
                observedAt = current?.observedAt ?: snapshot.fetchedAt,
                scene = adviceScene,
                weather = com.example.weather_app.model.AdviceWeather(
                    temperatureC = current?.temperatureC, feelsLikeC = current?.feelsLikeC,
                    condition = current?.conditionText, humidityPercent = current?.humidityPercent,
                    windSpeedMps = current?.windSpeedMps,
                    precipitationProbabilityPercent = snapshot.hourly.firstOrNull { it.timeMillis >= snapshot.fetchedAt }?.precipitationProbabilityPercent,
                    next24hMinC = snapshot.alignedHourly?.minOfOrNull { it.temperature }?.toDouble(),
                    next24hMaxC = snapshot.alignedHourly?.maxOfOrNull { it.temperature }?.toDouble(),
                    sunshineHours = daily?.sunshineHours,
                    uvIndex = daily?.uvIndex,
                ),
            ))
            advice = (result as? AppResult.Success)?.value
            adviceLoading = false
        }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        state.start(context.getSharedPreferences("weather_startup", android.content.Context.MODE_PRIVATE))
    }
    BackHandler(enabled = showCities || showTrend || showImages || showLocalData || selectedDay != null) {
        navigate("weather")
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Sky, background = Paper, surface = Color.White)) {
        val navigationColors = androidx.compose.material3.NavigationBarItemDefaults.colors(
            selectedIconColor = Sky,
            selectedTextColor = Ink,
            indicatorColor = Color(0xFFEAF1FF),
            unselectedIconColor = Muted,
            unselectedTextColor = Muted,
        )
        Scaffold(
            containerColor = Paper,
            bottomBar = {
                if (!showCities) {
                    NavigationBar(containerColor = Color.White) {
                        NavigationBarItem(
                            selected = !showCities && !showImages && !showLocalData,
                            onClick = { navigate("weather") },
                            icon = { Icon(painterResource(R.drawable.ic_nav_weather), contentDescription = null) },
                            label = { Text("天气", fontSize = 12.sp) },
                            colors = navigationColors,
                        )
                        NavigationBarItem(selected=showImages,onClick={navigate("images")},icon={Icon(painterResource(R.drawable.ic_nav_images), contentDescription = null)},label={Text("实景", fontSize = 12.sp)},colors=navigationColors)
                        NavigationBarItem(selected=showLocalData,onClick={navigate("local")},icon={Icon(painterResource(R.drawable.ic_nav_local_data), contentDescription = null)},label={Text("本地数据", fontSize = 12.sp)},colors=navigationColors)
                    }
                }
            },
        ) { inset ->
            when {
                showImages -> com.example.weather_app.ui.ImageShareScreen(
                    graph,state.cityUi.cities.firstOrNull{it.id==state.cityUi.currentId},
                    modifier=Modifier.padding(inset))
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
                    alertRepository = graph.weatherAlertRepository,
                )

                selectedDay != null -> state.snapshot?.let { snapshot ->
                    DailyWeatherDetailScreen(snapshot, selectedDay!!, Modifier.padding(inset)) { selectedDay = null }
                }

                showTrend -> {
                    // 趋势数据统一由 Repository 计算（唯一判定口径），页面不再自行重算。
                    val forecastResult = state.forecast()
                    TrendScreen(
                        home = state.weatherUi.home,
                        forecast = (forecastResult as? AppResult.Success)?.value,
                        unavailableReason = (forecastResult as? AppResult.Failure)
                            ?.let { it.detail ?: it.error.defaultMessage },
                        onBack = { showTrend = false },
                        modifier = Modifier.padding(inset),
                    )
                }

                else -> HomeScreen(
                    weatherUi = state.weatherUi,
                    hasCities = state.cityUi.cities.isNotEmpty(),
                    advice = advice,
                    adviceLoading = adviceLoading,
                    adviceScene = adviceScene,
                    onAdviceScene = { adviceScene = it },
                    onAdviceRetry = { adviceRequest++ },
                    onOpenDay = { selectedDay = it },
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
    advice: com.example.weather_app.model.AdviceBundle?,
    adviceLoading: Boolean,
    adviceScene: com.example.weather_app.model.AdviceScene,
    onAdviceScene: (com.example.weather_app.model.AdviceScene) -> Unit,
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
    val home = weatherUi.home
    when {
        home != null -> WeatherScreen(
            home = home,
            advice = advice,
            adviceLoading = adviceLoading,
            adviceScene = adviceScene,
            onAdviceScene = onAdviceScene,
            onAdviceRetry = onAdviceRetry,
            onOpenDay = onOpenDay,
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
    advice: com.example.weather_app.model.AdviceBundle?,
    adviceLoading: Boolean,
    adviceScene: com.example.weather_app.model.AdviceScene,
    onAdviceScene: (com.example.weather_app.model.AdviceScene) -> Unit,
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
                    DailyForecast(home, onOpenDay)
                }
                TravelAdviceCard(advice?.let { listOf(
                    TravelAdviceTip("穿衣", it.clothing.text), TravelAdviceTip("出行", it.travel.text),
                    TravelAdviceTip("户外", it.outdoor.text), TravelAdviceTip("温差", it.temperatureChange.text),
                ) }, adviceLoading, adviceScene, onAdviceScene, onAdviceRetry)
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

/** 日预报标题：按实际返回天数显示（FR-009：只有 3 天就写「未来3天」，不硬编码五天）。 */
private fun daySectionTitle(days: List<DaySummary>): String =
    if (days.isEmpty()) "多日预报" else "未来${days.size}天"

@Composable
private fun CurrentWeather(
    home: HomeViewData,
    refreshing: Boolean,
    onOpenCities: () -> Unit,
    onRefresh: () -> Unit,
    onOpenDay: (DaySummary) -> Unit,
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

        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item {
                TemperatureTrendChart(forecast.allPoints, accent = weatherDetailColors(home?.condition.orEmpty()).second, timezone = forecast.timezone, startMillis = forecast.startMillis)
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

internal fun temperatureIndexAt(x: Float, width: Float, count: Int): Int =
    if (count <= 1 || width <= 0f) 0 else ((x / width).coerceIn(0f, 1f) * (count - 1)).roundToInt()

@Composable
private fun TemperatureTrendChart(forecast: List<HourlyWeather>, wholeDay: Boolean = false, accent: Color = Sky, timezone: String = java.time.ZoneId.systemDefault().id, startMillis: Long = forecast.firstOrNull()?.timeMillis ?: 0L) {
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
                    Text(if (wholeDay) hourLabel(point.timeMillis, timezone) else if (point.timeMillis == startMillis) "现在 · ${dateTimeLabel(point.timeMillis, timezone)}" else dateTimeLabel(point.timeMillis, timezone),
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
                    val area = Path().apply {
                        addPath(line)
                        lineTo(points.last().x, size.height)
                        lineTo(points.first().x, size.height)
                        close()
                    }
                    drawPath(area, Brush.verticalGradient(listOf(accent.copy(alpha = .18f), accent.copy(alpha = .01f))))
                    drawPath(line, accent, style = Stroke(width = 3.dp.toPx()))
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
                            Text(if (wholeDay) hourLabel(forecast[index].timeMillis, timezone) else if (forecast[index].timeMillis == startMillis) "现在" else "+${(forecast[index].timeMillis - startMillis) / 3_600_000L}h", color = Muted, fontSize = 10.sp)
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

internal fun dailyHourlyForecast(snapshot: com.example.weather_app.model.WeatherSnapshot, date: String): List<HourlyWeather> {
    val zone = java.time.ZoneId.of(snapshot.city.timezone)
    return snapshot.hourly.filter { java.time.Instant.ofEpochMilli(it.timeMillis).atZone(zone).toLocalDate().toString() == date }
        .sortedBy { it.timeMillis }.mapNotNull { hour -> hour.temperatureC?.let { HourlyWeather(hour.timeMillis, it.roundToInt()) } }
}

@Composable
private fun DailyForecast(home: HomeViewData, onOpenDay: (DaySummary) -> Unit) {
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

@Composable
private fun DailyWeatherDetailScreen(snapshot: com.example.weather_app.model.WeatherSnapshot, day: DaySummary, modifier: Modifier = Modifier, onBack: () -> Unit) {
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
                }
            }
        }
        if (hourly.size > 1) {
            item { TemperatureTrendChart(hourly, wholeDay = true, accent = accent, timezone = snapshot.city.timezone) }
        } else {
            item { Text("该日期逐小时温度暂不可用", color = Muted) }
        }
        item { Text("逐小时温度 · ${snapshot.city.timezone}", color = Ink, fontSize = 18.sp) }
        items(hourly, key = { it.timeMillis }) { hour ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(hourLabel(hour.timeMillis, snapshot.city.timezone), color = Ink, modifier = Modifier.weight(1f))
                Text("${hour.temperature}°", color = accent, fontSize = 20.sp)
            }
        }
    }
}

@Composable
internal fun TravelAdviceCard(
    advice: List<TravelAdviceTip>?, loading: Boolean,
    scene: com.example.weather_app.model.AdviceScene,
    onScene: (com.example.weather_app.model.AdviceScene) -> Unit,
    onRetry: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE9F3F0)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("智能生活建议", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("生活小贴士", color = Color(0xFF537F72), fontSize = 11.sp,
                    modifier = Modifier.background(Color.White.copy(alpha = .7f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.example.weather_app.model.AdviceScene.entries.forEach { option ->
                    val label = when (option) {
                        com.example.weather_app.model.AdviceScene.GENERAL -> "日常"
                        com.example.weather_app.model.AdviceScene.COMMUTE -> "通勤"
                        com.example.weather_app.model.AdviceScene.OUTDOOR -> "户外"
                    }
                    androidx.compose.material3.FilterChip(selected = scene == option, onClick = { onScene(option) }, label = { Text(label) })
                }
            }
            if (loading) {
                androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Color(0xFF537F72))
                Text("正在结合当前天气生成建议…", color = Ink, fontSize = 14.sp)
            } else if (advice == null) {
                Text("暂未获取建议，请稍后重试。", color = Ink, fontSize = 14.sp)
            } else {
                advice.forEach { tip ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = .62f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(tip.category, color = Color(0xFF537F72), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.width(42.dp).padding(top = 2.dp))
                        Text(tip.message, color = Ink, fontSize = 13.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
            if (!loading) {
                TextButton(onClick = onRetry) { Text("重新获取", color = Color(0xFF537F72)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CityScreen(
    cityUi: CityUiState,
    onQueryChange: (String) -> Unit,
    onAdd: (CityRef) -> Unit,
    onSelect: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearMessage: () -> Unit,
    modifier: Modifier = Modifier,
    alertRepository: com.example.weather_app.data.repo.WeatherAlertRepository =
        com.example.weather_app.data.repo.WeatherAlertRepository(com.example.weather_app.BuildConfig.ADVICE_API_URL),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val alertPreferences = remember { context.getSharedPreferences("weather_alerts", android.content.Context.MODE_PRIVATE) }
    var alertEmail by remember { mutableStateOf(alertPreferences.getString("recipient", "").orEmpty()) }
    var enabledAlertCities by remember {
        mutableStateOf(alertPreferences.getStringSet("city_ids", emptySet())?.toSet().orEmpty())
    }
    var alertBusyCities by remember { mutableStateOf(emptySet<String>()) }
    var alertMessage by remember { mutableStateOf<String?>(null) }
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("城市管理", color = Ink, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                    Text("添加常用城市，快速切换天气", color = Muted, fontSize = 12.sp)
                }
                CityManagementIllustration(Modifier.size(width = 78.dp, height = 56.dp))
            }
            OutlinedTextField(
                value = cityUi.query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                label = { Text("搜索城市") },
                placeholder = { Text("输入城市名称，例如 长沙") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null, tint = Muted) },
                trailingIcon = if (cityUi.query.isNotBlank()) ({
                    TextButton(onClick = { onQueryChange("") }) { Text("清除", color = Muted) }
                }) else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
            cityUi.message?.let { message ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(message, color = Sky, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClearMessage) { Text("知道了", color = Muted, fontSize = 12.sp) }
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("天气预警邮件", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = alertEmail,
                        onValueChange = { alertEmail = it; alertMessage = null },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        enabled = enabledAlertCities.isEmpty() && alertBusyCities.isEmpty(),
                        label = { Text("接收邮箱") }, placeholder = { Text("name@qq.com") },
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email),
                    )
                    Text("为需要关注的城市开启预警，风险天气每10分钟检查一次。", color = Muted, fontSize = 12.sp)
                    alertMessage?.let { Text(it, color = if (it.startsWith("已")) Sky else Color(0xFFC1502E), fontSize = 12.sp) }
                    if (enabledAlertCities.isNotEmpty()) Text("请先关闭所有城市的预警，再更换邮箱。", color = Muted, fontSize = 11.sp)
                }
            }
        }

        if (cityUi.query.isNotBlank()) {
            item {
                CitySectionTitle(
                    title = if (cityUi.searchError != null) "搜索失败" else "搜索结果",
                    trailing = if (cityUi.searching) "搜索中…" else cityUi.candidates.size.takeIf { it > 0 }?.let { "$it 个" },
                    error = cityUi.searchError != null,
                )
                cityUi.searchError?.let { Text(it, color = Color(0xFFC1502E), fontSize = 12.sp) }
                if (!cityUi.searching && cityUi.searchError == null && cityUi.candidates.isEmpty()) {
                    Text("没有匹配城市，换个关键词试试", color = Muted, fontSize = 13.sp)
                }
            }
            items(cityUi.candidates, key = { it.id }) { candidate ->
                val saved = candidate.id in cityUi.savedIds
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(Color.White).border(1.dp, Color(0xFFE9EEF6), RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(candidate.displayLabel, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    }
                    TextButton(onClick = { if (!saved) onAdd(candidate) }, enabled = !saved) {
                        Text(if (saved) "已添加" else "添加并查看", color = if (saved) Muted else Sky)
                    }
                }
            }
            item { Spacer(Modifier.height(18.dp)) }
        }

        item {
            CitySectionTitle("我的城市", "${cityUi.cities.size}/${CityRepository.MAX_CITIES}")
        }

        items(cityUi.cities, key = { it.id }) { city ->
            val isCurrent = city.id == cityUi.currentId
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(if (isCurrent) Color(0xFFF7FAFF) else Color.White)
                    .border(1.dp, if (isCurrent) Color(0xFFD9E5FF) else Color(0xFFE9EEF6), RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clickable { onSelect(city.id) }, verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(if (isCurrent) Color(0xFFEAF0FF) else Color(0xFFF1F4F8)), contentAlignment = Alignment.Center) {
                            Icon(painterResource(R.drawable.ic_cities), contentDescription = null, tint = if (isCurrent) Sky else Muted)
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(city.displayLabel, color = Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                if (isCurrent) {
                                    Text("当前", color = Sky, fontSize = 11.sp,
                                        modifier = Modifier.background(Color(0xFFEAF0FF), RoundedCornerShape(50))
                                            .padding(horizontal = 8.dp, vertical = 4.dp))
                                }
                            }
                            Text(cityUi.summaries[city.id] ?: "天气尚未加载", color = Muted, fontSize = 12.sp)
                        }
                    }
                TextButton(onClick = {
                    if (city.id in enabledAlertCities) {
                        alertBusyCities = alertBusyCities + city.id
                        scope.launch {
                            val savedEmail = alertPreferences.getString("recipient", "").orEmpty()
                            when (val result = alertRepository.setSubscription(savedEmail, city, false)) {
                                is com.example.weather_app.core.AppResult.Success -> {
                                    val next = enabledAlertCities - city.id
                                    enabledAlertCities = next
                                    alertPreferences.edit().putStringSet("city_ids", next).apply()
                                    onRemove(city.id)
                                }
                                is com.example.weather_app.core.AppResult.Failure -> alertMessage = "关闭该城市邮件预警失败，请检查服务连接后重试"
                            }
                            alertBusyCities = alertBusyCities - city.id
                        }
                    } else onRemove(city.id)
                }, modifier = Modifier.heightIn(min = 48.dp)) { Text("删除", color = Muted) }
                }
                androidx.compose.material3.HorizontalDivider(color = Color(0xFFE9EEF6))
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_mail), contentDescription = null, tint = if (city.id in enabledAlertCities) Sky else Muted, modifier = Modifier.size(18.dp))
                    Text("邮件天气预警", color = Ink, fontSize = 13.sp, modifier = Modifier.weight(1f).padding(start = 8.dp))
                    if (city.id in alertBusyCities) {
                        androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Switch(checked = city.id in enabledAlertCities, onCheckedChange = { enable ->
                            if (alertEmail.isBlank()) {
                                alertMessage = "请先填写接收邮箱"
                            } else {
                                alertBusyCities = alertBusyCities + city.id
                                scope.launch {
                                    val savedEmail = alertPreferences.getString("recipient", "").orEmpty()
                                    val targetEmail = if (enable) alertEmail.trim() else savedEmail
                                    when (val result = alertRepository.setSubscription(targetEmail, city, enable)) {
                                        is com.example.weather_app.core.AppResult.Success -> {
                                            alertEmail = targetEmail
                                            val next = if (enable) enabledAlertCities + city.id else enabledAlertCities - city.id
                                            enabledAlertCities = next
                                            alertPreferences.edit().putString("recipient", targetEmail).putStringSet("city_ids", next).apply()
                                            alertMessage = if (enable) "已开启${city.name}天气邮件预警" else "已关闭${city.name}天气邮件预警"
                                        }
                                        is com.example.weather_app.core.AppResult.Failure -> {
                                            val code = result.detail?.let { runCatching { org.json.JSONObject(it).optString("error") }.getOrNull() ?: it }
                                            alertMessage = when (code) {
                                                "SMTP_NOT_CONFIGURED" -> "服务端尚未配置 QQ 邮箱 SMTP"
                                                "INVALID_INPUT" -> "请检查邮箱地址"
                                                else -> "预警设置失败，请检查服务连接后重试"
                                            }
                                        }
                                    }
                                    alertBusyCities = alertBusyCities - city.id
                                }
                            }
                        }, modifier = Modifier.heightIn(min = 48.dp))
                    }
                }
            }
        }

        if (cityUi.cities.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(20.dp)) {
                    Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        CityManagementIllustration(Modifier.size(width = 76.dp, height = 54.dp))
                        Text("还没有城市，搜索后添加即可查看天气", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(start = 14.dp))
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun CitySectionTitle(title: String, trailing: String? = null, error: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = if (error) Color(0xFFC1502E) else Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        trailing?.let { Text(it, color = Muted, fontSize = 12.sp) }
    }
}

@Composable
private fun CityManagementIllustration(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawCircle(Color(0xFFFFD987), radius = h * .15f, center = androidx.compose.ui.geometry.Offset(w * .73f, h * .25f))
        drawCircle(Color(0xFFBBD8F7), radius = h * .21f, center = androidx.compose.ui.geometry.Offset(w * .40f, h * .38f))
        drawCircle(Color(0xFFBBD8F7), radius = h * .25f, center = androidx.compose.ui.geometry.Offset(w * .57f, h * .33f))
        drawCircle(Color(0xFFBBD8F7), radius = h * .18f, center = androidx.compose.ui.geometry.Offset(w * .73f, h * .40f))
        val baseline = h * .92f
        val buildings = listOf(
            Triple(.08f, .38f, Color(0xFF9CBCE8)),
            Triple(.29f, .54f, Color(0xFF83A8DB)),
            Triple(.55f, .43f, Color(0xFFA9C4E8)),
            Triple(.77f, .31f, Color(0xFF91B3E0)),
        )
        buildings.forEachIndexed { index, (x, height, color) ->
            val left = w * x
            val buildingWidth = w * if (index == 1) .20f else .17f
            val top = baseline - h * height
            drawRoundRect(color, androidx.compose.ui.geometry.Offset(left, top),
                androidx.compose.ui.geometry.Size(buildingWidth, baseline - top),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
            repeat(2) { row ->
                drawCircle(Color.White.copy(alpha = .78f), radius = 1.2.dp.toPx(),
                    center = androidx.compose.ui.geometry.Offset(left + buildingWidth * .35f, top + h * (.12f + row * .13f)))
                drawCircle(Color.White.copy(alpha = .78f), radius = 1.2.dp.toPx(),
                    center = androidx.compose.ui.geometry.Offset(left + buildingWidth * .68f, top + h * (.12f + row * .13f)))
            }
        }
    }
}

