package com.example.weather_app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.weather_app.core.AppResult
import com.example.weather_app.data.local.LocalStore
import com.example.weather_app.domain.TravelWindowEvaluator
import com.example.weather_app.domain.MAX_RAIN_PERCENT
import com.example.weather_app.domain.MAX_WIND_MPS
import com.example.weather_app.domain.evaluateSnapshot
import com.example.weather_app.domain.validTravelRange
import com.example.weather_app.model.UserPreferences
import com.example.weather_app.model.WeatherSnapshot
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun weatherTime(time: Long?, zone: String, pattern: String = "HH:mm"): String =
    time?.let { DateTimeFormatter.ofPattern(pattern).withZone(ZoneId.of(zone)).format(Instant.ofEpochMilli(it)) } ?: "暂无"

@Composable
internal fun WeatherExtras(snapshot: WeatherSnapshot) {
    val zone = snapshot.city.timezone
    val today = weatherTime(snapshot.fetchedAt, zone, "uuuu-MM-dd")
    val daily = snapshot.daily.firstOrNull { it.date == today }
    val air = snapshot.airQuality
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("空气质量与日照", style = MaterialTheme.typography.titleMedium)
            Text("美国 AQI ${air?.usAqi?.let { "%.0f".format(it) } ?: "暂无"} · PM2.5 ${air?.pm25?.let { "%.1f µg/m³".format(it) } ?: "暂无"}")
            Text("能见度 ${snapshot.current?.visibilityMeters?.let { "%.1f km".format(it / 1000) } ?: "暂无"}")
            Text("${weatherTime(snapshot.fetchedAt, zone, "M月d日")} · 日出 ${weatherTime(daily?.sunriseMillis, zone)} · 日落 ${weatherTime(daily?.sunsetMillis, zone)}")
            if (air != null) Text("Open-Meteo / CAMS ENSEMBLE · 模型估计 · ${weatherTime(air.observedAt, zone, "M/d HH:mm")}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun TravelWindowCard(snapshot: WeatherSnapshot, store: LocalStore, evaluator: TravelWindowEvaluator) {
    val scope = rememberCoroutineScope()
    var preferences by remember(store) { mutableStateOf<UserPreferences?>(null) }
    var readError by remember(store) { mutableStateOf(false) }
    var revision by remember(store) { mutableIntStateOf(0) }
    LaunchedEffect(store, revision) {
        when (val result = store.readPreferences()) {
            is AppResult.Success -> { preferences = result.value; readError = false }
            is AppResult.Failure -> readError = true
        }
    }
    var now by remember(snapshot) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(snapshot) {
        while (true) {
            now = System.currentTimeMillis()
            val untilExpiry = snapshot.forecastExpiresAt - now
            delay(if (untilExpiry > 0) minOf(60_000L, untilExpiry) else 60_000L)
        }
    }
    val zone = snapshot.city.timezone
    val windows = remember(snapshot, preferences, now, evaluator) {
        preferences?.let { evaluator.evaluateSnapshot(snapshot, it, now) }
    }
    var editing by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("出行天气窗口 · 未来24小时", style = MaterialTheme.typography.titleMedium)
            when (windows) {
                is AppResult.Success -> {
                    if (windows.value.isEmpty()) Text("暂无符合条件的时段；缺少数据的小时不参与推荐")
                    windows.value.forEach { window ->
                        Text("${weatherTime(window.startMillis, zone, "M/d HH:mm")} — ${weatherTime(window.endMillis, zone, "M/d HH:mm")}")
                        Text(window.reason, style = MaterialTheme.typography.bodySmall)
                    }
                }
                is AppResult.Failure -> Text(windows.detail ?: windows.error.defaultMessage)
                null -> if (readError) TextButton(onClick = { revision++ }) { Text("读取偏好失败，点击重试") }
                    else Text("正在读取出行偏好")
            }
            preferences?.let {
                Text("白天连续至少2小时 · ${it.comfortableMinC}–${it.comfortableMaxC}°C · 降雨<${MAX_RAIN_PERCENT.toInt()}% · 风速<${MAX_WIND_MPS.toInt()} m/s")
                TextButton(onClick = { editing = true }) { Text("调整舒适温度") }
            }
            Text("预报更新 ${weatherTime(snapshot.fetchedAt, zone, "M/d HH:mm")} · 经验规则，非官方预警", style = MaterialTheme.typography.bodySmall)
        }
    }
    val saved = preferences
    if (editing && saved != null) {
        var min by remember { mutableStateOf(saved.comfortableMinC.toString()) }
        var max by remember { mutableStateOf(saved.comfortableMaxC.toString()) }
        var error by remember { mutableStateOf<String?>(null) }
        var saving by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!saving) editing = false },
            title = { Text("出行舒适温度") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(min, { min = it }, label = { Text("最低温度 (°C)") }, singleLine = true, enabled = !saving)
                    OutlinedTextField(max, { max = it }, label = { Text("最高温度 (°C)") }, singleLine = true, enabled = !saving)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { min = "15"; max = "28"; error = null }, enabled = !saving) { Text("恢复默认") }
                }
            },
            confirmButton = {
                TextButton(enabled = !saving, onClick = {
                    val next = saved.copy(comfortableMinC = min.toDoubleOrNull() ?: Double.NaN, comfortableMaxC = max.toDoubleOrNull() ?: Double.NaN)
                    if (!next.validTravelRange()) error = "请输入 −20 至 45°C 的温度，且最低温度小于最高温度"
                    else {
                        saving = true
                        scope.launch {
                            when (val result = store.savePreferences(next)) {
                                is AppResult.Success -> { preferences = next; editing = false }
                                is AppResult.Failure -> error = result.detail ?: result.error.defaultMessage
                            }
                            saving = false
                        }
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editing = false }, enabled = !saving) { Text("取消") } },
        )
    }
}
