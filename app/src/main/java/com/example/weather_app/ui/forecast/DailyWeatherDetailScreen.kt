package com.example.weather_app.ui.forecast

import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.weather_app.model.DaySummary
import com.example.weather_app.ui.common.Ink
import com.example.weather_app.ui.common.Muted
import com.example.weather_app.ui.common.Paper
import com.example.weather_app.ui.common.weatherDetailColors
import com.example.weather_app.ui.common.hourLabel
import com.example.weather_app.ui.common.temperatureRange
import com.example.weather_app.ui.common.WeatherGlyph
import com.example.weather_app.R

/**
 * 每日天气详情：从同一份天气快照读取当天最高/最低温、日照、紫外线和日出日落。
 * 按所选日期筛出逐小时温度，复用 TemperatureTrendChart，并展示可滚动的逐小时列表。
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
        item { Text("逐小时温度 · ${snapshot.city.timezone}", color = Ink, fontSize = 18.sp) }
        items(hourly, key = { it.timeMillis }) { hour ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(hourLabel(hour.timeMillis, snapshot.city.timezone), color = Ink, modifier = Modifier.weight(1f))
                Text("${hour.temperature}°", color = accent, fontSize = 20.sp)
            }
        }
    }
}
