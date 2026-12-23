package com.example.weather_app.ui.forecast

import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.weather_app.model.ForecastViewData
import com.example.weather_app.ui.HomeViewData
import com.example.weather_app.ui.common.Ink
import com.example.weather_app.ui.common.Muted
import com.example.weather_app.ui.common.Sky
import com.example.weather_app.ui.common.weatherDetailColors
import com.example.weather_app.ui.common.dateTimeLabel
import com.example.weather_app.R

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
