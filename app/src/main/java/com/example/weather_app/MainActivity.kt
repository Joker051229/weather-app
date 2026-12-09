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
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

private val Ink = Color(0xFF142A4F)
private val Muted = Color(0xFF8996AA)
private val Sky = Color(0xFF527DEB)
private val Paper = Color(0xFFF4F7FC)

data class CityWeather(
    val name: String,
    val temperature: Int,
    val condition: String,
    val high: Int,
    val low: Int,
)

data class HourlyWeather(val timeMillis: Long, val temperature: Int) {
    val hour: String get() = java.text.SimpleDateFormat("HH:mm", java.util.Locale.CHINA).format(java.util.Date(timeMillis))
    val dateTime: String get() = java.text.SimpleDateFormat("M月d日 HH:mm", java.util.Locale.CHINA).format(java.util.Date(timeMillis))
}

internal fun demoHourlyForecast(nowMillis: Long, temperature: Int): List<HourlyWeather> =
    (0..24).map { index ->
        val change = when {
            index < 7 -> index / 2
            index < 17 -> 3 - (index - 7) / 2
            else -> -2 + (index - 17) / 2
        }
        HourlyWeather(nowMillis + index * 3_600_000L, temperature + change)
    }

data class WeatherScreenData(
    val city: CityWeather,
    val feelsLike: Int,
    val humidity: Int,
    val windLevel: Int,
    val pressure: Int,
    val hourlyForecast: List<HourlyWeather>,
    val dailyForecast: List<CityWeather>,
)

interface WeatherDataSource {
    suspend fun getWeather(cityName: String): WeatherScreenData
    suspend fun searchCities(keyword: String): List<String>
}

private class DemoWeatherDataSource : WeatherDataSource {
    private val knownCities = listOf("杭州", "上海", "广州")

    override suspend fun getWeather(cityName: String): WeatherScreenData {
        val city = when (cityName) {
            "上海" -> CityWeather("上海", 24, "多云", 27, 20)
            "广州" -> CityWeather("广州", 30, "阵雨", 32, 25)
            else -> CityWeather(cityName, 26, "晴间多云", 29, 21)
        }
        return WeatherScreenData(
            city = city,
            feelsLike = city.temperature - 1,
            humidity = 58,
            windLevel = 2,
            pressure = 1013,
            hourlyForecast = demoHourlyForecast(System.currentTimeMillis(), city.temperature),
            dailyForecast = (0..4).map {
                CityWeather(
                    listOf("今天", "周四", "周五", "周六", "周日")[it],
                    city.temperature - it,
                    if (it == 2) "阵雨" else "晴间多云",
                    city.high - it,
                    city.low + it,
                )
            },
        )
    }

    override suspend fun searchCities(keyword: String): List<String> =
        knownCities.filter { it.contains(keyword.trim(), ignoreCase = true) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(19, 136, 215)
        setContent { WeatherApp() }
    }
}

@Composable
private fun WeatherApp() {
    val dataSource = remember { DemoWeatherDataSource() }
    val cities = remember {
        mutableStateListOf(
            CityWeather("杭州", 26, "晴间多云", 29, 21),
            CityWeather("上海", 24, "多云", 27, 20),
            CityWeather("广州", 30, "阵雨", 32, 25),
        )
    }
    var selectedCity by remember { mutableStateOf<CityWeather?>(cities.firstOrNull()) }
    var weatherData by remember { mutableStateOf<WeatherScreenData?>(null) }
    var cityPage by remember { mutableStateOf(false) }
    var hourlyPage by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(selectedCity?.name) {
        weatherData = selectedCity?.let { dataSource.getWeather(it.name) }
    }
    BackHandler(enabled = cityPage || hourlyPage) {
        if (cityPage) cityPage = false else hourlyPage = false
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Sky, background = Paper, surface = Color.White)) {
        Scaffold(
            containerColor = Paper,
            bottomBar = {
                if (cityPage) {
                    NavigationBar(containerColor = Color.White) {
                        NavigationBarItem(
                            selected = false,
                            onClick = { cityPage = false },
                            icon = { Text("☼", fontSize = 20.sp) },
                            label = { Text("天气") },
                        )
                        NavigationBarItem(
                            selected = true,
                            onClick = { cityPage = true },
                            icon = { Text("⌖", fontSize = 20.sp) },
                            label = { Text("城市") },
                        )
                    }
                }
            },
        ) { inset ->
            if (cityPage) {
                CityScreen(
                    cities = cities,
                    selectedCity = selectedCity,
                    onSelect = { selectedCity = it; cityPage = false; hourlyPage = false },
                    onAdd = { name ->
                        if (cities.none { it.name == name }) {
                            cities.add(CityWeather(name, 23, "多云", 26, 18))
                        }
                    },
                    onRemove = { city ->
                        cities.remove(city)
                        if (selectedCity == city) selectedCity = cities.firstOrNull()
                    },
                    modifier = Modifier.padding(inset),
                )
            } else if (hourlyPage) {
                weatherData?.let {
                    HourlyDetailScreen(
                        city = it.city,
                        forecast = it.hourlyForecast,
                        modifier = Modifier.padding(inset),
                        onBack = { hourlyPage = false },
                    )
                }
            } else {
                if (selectedCity == null) {
                    Box(Modifier.fillMaxSize().padding(inset), contentAlignment = Alignment.Center) {
                        Text("添加一座城市，开始查看天气", color = Muted)
                    }
                } else {
                    weatherData?.let {
                        WeatherScreen(
                            it,
                            Modifier.fillMaxSize(),
                            onOpenCities = { cityPage = true },
                            onOpenHourly = { hourlyPage = true },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WeatherScreen(
    weather: WeatherScreenData,
    modifier: Modifier = Modifier,
    onOpenCities: () -> Unit,
    onOpenHourly: () -> Unit,
) {
    val city = weather.city
    LazyColumn(modifier.fillMaxSize()) {
        item {
            CurrentWeather(weather, onOpenCities)
        }
        item {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpenHourly).padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("逐小时", color = Ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                        Text("查看从现在到 24 小时后的温度变化", color = Muted, fontSize = 12.sp)
                    }
                    Text("›", color = Sky, fontSize = 28.sp)
                }
                HourlyForecast(weather.hourlyForecast.take(8), onClick = onOpenHourly)
                Text("未来五天", color = Ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                DailyForecast(weather.dailyForecast)
                Text("演示天气数据 · 接入天气服务后显示实时信息", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 18.dp))
            }
        }
    }
}

@Composable
private fun CurrentWeather(weather: WeatherScreenData, onOpenCities: () -> Unit) {
    val city = weather.city
    val isRain = city.condition.contains("雨")
    val isSnow = city.condition.contains("雪")
    val isThunder = city.condition.contains("雷")
    val isCloudy = city.condition.contains("云") || city.condition.contains("阴") || isRain || isSnow || isThunder
    val skyColors = when {
        isThunder -> listOf(Color(0xFF344458), Color(0xFF718492), Color(0xFFC8D5D6))
        isRain -> listOf(Color(0xFF52718E), Color(0xFFA8C0CD), Color(0xFFD6E2E3))
        isSnow -> listOf(Color(0xFF76AFCB), Color(0xFFCAE3EC), Color(0xFFEEF7F5))
        city.condition.contains("阴") -> listOf(Color(0xFF769EAE), Color(0xFFB8D2D7), Color(0xFFDFECE8))
        isCloudy -> listOf(Color(0xFF198AC0), Color(0xFF8DD0DE), Color(0xFFD8ECE2))
        else -> listOf(Color(0xFF1388D7), Color(0xFF86D8F2), Color(0xFFE2F6F3))
    }
    Box(
        Modifier.fillMaxWidth().height(610.dp).background(Brush.verticalGradient(skyColors)),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (!isCloudy || city.condition.contains("晴")) {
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
                city.condition.contains("阴") -> Color(0xFFE9F0EF)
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
                    Text("${city.name}  ·  中国", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    Text("${java.time.LocalDate.now().monthValue}月${java.time.LocalDate.now().dayOfMonth}日  ·  今日", color = Color.White.copy(alpha = .88f), fontSize = 12.sp)
                }
                IconButton(onClick = onOpenCities) { Text("☰", color = Color.White, fontSize = 23.sp) }
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${city.temperature}", color = Color.White, fontSize = 82.sp, fontWeight = FontWeight.Light, letterSpacing = (-4).sp)
                Text("°", color = Color.White, fontSize = 47.sp, fontWeight = FontWeight.Light)
                Spacer(Modifier.width(12.dp))
                Text(city.condition, color = Color.White, fontSize = 15.sp)
            }
            Spacer(Modifier.weight(1f))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = .88f)),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Detail("体感温度", "${weather.feelsLike}°", "当前")
                        Detail("湿度", "${weather.humidity}%", "相对湿度")
                        Detail("风力", "${weather.windLevel}级", "当前风速")
                        Detail("气压", "${weather.pressure}", "hPa")
                    }
                    Spacer(Modifier.height(4.dp))
                    androidx.compose.material3.HorizontalDivider(color = Ink.copy(alpha = .1f))
                    Spacer(Modifier.height(8.dp))
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        weather.dailyForecast.take(3).forEach { day ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(day.name, color = Ink, fontSize = 11.sp)
                                WeatherGlyph(day.condition, Sky, Modifier.size(22.dp))
                                Text("${day.low}° / ${day.high}°", color = Ink, fontSize = 11.sp)
                            }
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
private fun HourlyForecast(forecast: List<HourlyWeather>, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            forecast.forEach { hour ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(hour.hour, color = Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(9.dp))
                    WeatherGlyph("晴", Color(0xFFE9AE39), Modifier.size(22.dp))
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
private fun HourlyDetailScreen(
    city: CityWeather,
    forecast: List<HourlyWeather>,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
) {
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ 返回", color = Sky, fontSize = 16.sp) }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("24小时温度趋势", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text("${city.name} · 从现在到 24 小时后", color = Muted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        TemperatureTrendChart(forecast)
        Text("演示数据 · 尚未接入天气服务", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(14.dp))
        Text("逐小时预报", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(forecast.size) { index ->
                val hour = forecast[index]
                val change = hour.temperature - (forecast.getOrNull(index - 1)?.temperature ?: hour.temperature)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(hour.dateTime, color = if (index == 0) Sky else Ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text(when (index) { 0 -> "现在"; 24 -> "+24小时"; else -> "预报" }, color = Muted, fontSize = 12.sp)
                    Spacer(Modifier.width(18.dp))
                    Text("${hour.temperature}°", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(16.dp))
                    Text(if (index == 0 || change == 0) "—" else "%+d°".format(change), color = Muted, fontSize = 12.sp, modifier = Modifier.width(38.dp))
                }
                androidx.compose.material3.HorizontalDivider(color = Ink.copy(alpha = .07f))
            }
        }
    }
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
private fun DailyForecast(forecast: List<CityWeather>) {
    Column {
        forecast.forEach { day ->
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(day.name, color = Ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
                WeatherGlyph(day.condition, if (day.condition.contains("雨")) Sky else Color(0xFFE9AE39), Modifier.size(22.dp))
                Text(day.condition, color = Muted, fontSize = 13.sp, modifier = Modifier.width(70.dp).padding(start = 8.dp))
                Text("${day.low}°   ━━━   ${day.high}°", color = Ink, fontSize = 13.sp)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CityScreen(
    cities: List<CityWeather>,
    selectedCity: CityWeather?,
    onSelect: (CityWeather) -> Unit,
    onAdd: (String) -> Unit,
    onRemove: (CityWeather) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    Column(modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 22.dp)) {
            Text("城市管理", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
        Text("添加常看的城市，轻点即可切换", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 5.dp, bottom = 20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                placeholder = { Text("输入城市名称") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { query.trim().takeIf(String::isNotEmpty)?.let(onAdd); query = "" }),
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { query.trim().takeIf(String::isNotEmpty)?.let(onAdd); query = "" },
                colors = ButtonDefaults.buttonColors(containerColor = Sky),
                shape = RoundedCornerShape(14.dp),
            ) { Text("添加") }
        }
        Spacer(Modifier.height(20.dp))
        Text("我的城市  ·  ${cities.size}", color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(cities, key = { it.name }) { city ->
                Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clickable { onSelect(city) }, verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(38.dp).clip(CircleShape).background(Color(0xFFEAF0FF)), contentAlignment = Alignment.Center) {
                            WeatherGlyph(city.condition, Sky, Modifier.size(25.dp))
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(city.name + if (city == selectedCity) "  ·  当前" else "", color = Ink, fontWeight = FontWeight.SemiBold)
                            Text(city.condition, color = Muted, fontSize = 12.sp)
                        }
                        Text("${city.temperature}°", color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Light)
                    }
                    TextButton(onClick = { onRemove(city) }) { Text("删除", color = Muted) }
                }
            }
            if (cities.isEmpty()) {
                item { Text("还没有添加城市", color = Muted, modifier = Modifier.padding(vertical = 24.dp)) }
            }
            item {
                Spacer(Modifier.height(12.dp))
                Text("当前城市天气为演示数据", color = Muted, fontSize = 12.sp)
            }
        }
    }
}

