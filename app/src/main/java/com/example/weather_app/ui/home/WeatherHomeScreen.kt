package com.example.weather_app.ui.home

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.weather_app.ui.WeatherPhase
import com.example.weather_app.ui.WeatherUiState
import com.example.weather_app.ui.common.Ink
import com.example.weather_app.ui.common.Muted
import com.example.weather_app.ui.common.Sky
import com.example.weather_app.ui.common.conditionAt
import com.example.weather_app.ui.common.daySectionTitle
import com.example.weather_app.ui.forecast.HourlyForecast
import com.example.weather_app.ui.forecast.DailyForecast
import com.example.weather_app.ui.advice.TravelAdviceTip
import com.example.weather_app.ui.advice.TravelAdviceCard

/**
 * 天气首页：负责加载、失败、空城市和正常天气四种页面状态。
 * 收到 HomeViewData 后组合各功能组件；点击行为通过回调交给 WeatherApp 导航。
 */
@Composable
internal fun HomeScreen(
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
    // 优先显示已有天气；只有确实没有数据时，才显示加载、失败或添加城市提示。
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
