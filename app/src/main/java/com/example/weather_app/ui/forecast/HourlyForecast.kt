package com.example.weather_app.ui.forecast

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.weather_app.HourlyWeather
import com.example.weather_app.ui.common.*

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
