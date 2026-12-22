package com.example.weather_app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import com.example.weather_app.core.AppResult
import com.example.weather_app.model.DaySummary
import com.example.weather_app.ui.common.Ink
import com.example.weather_app.ui.common.Muted
import com.example.weather_app.ui.common.Sky
import com.example.weather_app.ui.common.Paper
import com.example.weather_app.ui.home.HomeScreen
import com.example.weather_app.ui.forecast.TrendScreen
import com.example.weather_app.ui.forecast.DailyWeatherDetailScreen
import com.example.weather_app.ui.advice.rememberLifeAdvice
import com.example.weather_app.ui.city.CityScreen
import com.example.weather_app.R
import com.example.weather_app.BuildConfig

/**
 * 应用页面装配与导航。
 * 1. 取得 AppGraph 和天气状态；2. 处理返回键与底部导航；3. 把数据和点击事件传给各功能页面。
 * 具体绘图、建议请求和城市操作分别由独立模块负责。
 */
@Composable
internal fun WeatherApp() {
    val scope = rememberCoroutineScope()
    // 进程级装配：配置变化（转屏）不会丢掉内存态城市与缓存。
    val graph = remember { AppContainer.graph }
    val state = remember { WeatherAppState(graph, scope) }

    // 页面导航状态：决定当前显示首页、城市管理、趋势、实景还是本地数据。
    var showCities by remember { mutableStateOf(false) }
    var showTrend by remember { mutableStateOf(false) }
    var showImages by remember { mutableStateOf(false) }
    var showLocalData by remember { mutableStateOf(false) }
    var selectedDay by remember { mutableStateOf<DaySummary?>(null) }
    val context=LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    fun navigate(page:String) {
        showCities=page=="cities";showImages=page=="images";showLocalData=page=="local";showTrend=false
        selectedDay = null
    }

    // 天气快照更新或切换建议场景时，由独立的生活建议模块重新请求。
    val lifeAdvice = rememberLifeAdvice(state.snapshot, graph.adviceRepository)

    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (BuildConfig.DEBUG) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.example.weather_app.data.repo.ImageServiceSettings(context).importLocalPreview(context)
        }
        state.start(context.getSharedPreferences("weather_startup", android.content.Context.MODE_PRIVATE))
    }
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) state.refreshIfStale()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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
                    advice = lifeAdvice.advice,
                    adviceLoading = lifeAdvice.loading,
                    adviceScene = lifeAdvice.scene,
                    onAdviceScene = { lifeAdvice.scene = it },
                    onAdviceRetry = { lifeAdvice.retry() },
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
