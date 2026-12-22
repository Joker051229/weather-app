package com.example.weather_app.ui.home

import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.weather_app.model.DaySummary
import com.example.weather_app.ui.HomeViewData
import com.example.weather_app.ui.common.Ink
import com.example.weather_app.ui.common.Muted
import com.example.weather_app.ui.common.Sky
import com.example.weather_app.ui.common.valueOrDash
import com.example.weather_app.ui.common.windSpeedHint
import com.example.weather_app.ui.common.formatIn
import com.example.weather_app.ui.common.temperatureRange
import com.example.weather_app.ui.common.WeatherGlyph
import com.example.weather_app.R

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
