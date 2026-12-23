package com.example.weather_app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.weather_app.BuildConfig
import com.example.weather_app.R
import com.example.weather_app.core.AppResult
import com.example.weather_app.domain.TravelWindowEvaluator
import com.example.weather_app.domain.TravelWindowRules
import com.example.weather_app.feature.AdviceRepository
import com.example.weather_app.feature.BackendAdviceRepository
import com.example.weather_app.feature.CityRepository
import com.example.weather_app.feature.CityScreen
import com.example.weather_app.feature.DailyWeatherDetailScreen
import com.example.weather_app.feature.HomeScreen
import com.example.weather_app.feature.HttpJsonClient
import com.example.weather_app.feature.ImageRepository
import com.example.weather_app.feature.ImageShareScreen
import com.example.weather_app.feature.InMemoryLocalStore
import com.example.weather_app.feature.LocalDataScreen
import com.example.weather_app.feature.LocalStore
import com.example.weather_app.feature.OpenMeteoGateway
import com.example.weather_app.feature.TrendScreen
import com.example.weather_app.feature.UnconfiguredImageRepository
import com.example.weather_app.feature.WeatherAppState
import com.example.weather_app.feature.WeatherRepository
import com.example.weather_app.feature.rememberLifeAdvice
import com.example.weather_app.model.DaySummary
import com.example.weather_app.ui.common.Ink
import com.example.weather_app.ui.common.Muted
import com.example.weather_app.ui.common.Paper
import com.example.weather_app.ui.common.Sky
import kotlinx.coroutines.launch

/**
 * 应用装配与页面导航：本功能的页面、处理和数据实现集中在本文件。
 * 讲解顺序：MainActivity → AppContainer → AppGraph → WeatherApp → 各功能页面。
 * 公共数据结构在 model/，页面切换在 ui/WeatherApp.kt；服务端仍独立运行。
 */

// ========================================================================
// 1. Compose 页面入口与导航事件绑定
// ========================================================================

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

    // 天气快照更新时，由生活建议模块请求一组综合建议，在首页展示四类内容。
    val lifeAdvice = rememberLifeAdvice(state.snapshot, graph.adviceRepository)

    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (BuildConfig.DEBUG) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.example.weather_app.feature.ImageServiceSettings(context).importLocalPreview(context)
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
                showImages -> com.example.weather_app.feature.ImageShareScreen(
                    graph,state.cityUi.cities.firstOrNull{it.id==state.cityUi.currentId},
                    modifier=Modifier.padding(inset))
                showLocalData -> com.example.weather_app.feature.LocalDataScreen(graph,onRecall={city->scope.launch {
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

// ========================================================================
// 2. 进程级依赖容器
// ========================================================================

/**
 * 进程级装配容器。
 *
 * 为什么不是 `remember { AppGraph.production() }`：`remember` 只活在一次 Composition 里，
 * 屏幕旋转会重建 Activity 并丢掉内存态 LocalStore，城市列表与缓存随之清空（FR-007）。
 * 放在 object 的懒加载单例里，配置变化时状态仍在；进程被杀后仍由 SQLite 实现负责恢复。
 */
object AppContainer {
    private lateinit var context: android.content.Context
    /** Retain only the application context, never an Activity. Call before the first composition. */
    fun initialize(context: android.content.Context) { this.context = context.applicationContext }
    val graph: AppGraph by lazy { AppGraph.production(context) }
}

// ========================================================================
// 3. 数据库、网络与各功能组件装配
// ========================================================================

/**
 * ============================================================================
 * 唯一装配点：所有模块实现都在这里被接上。
 * ============================================================================
 * 队友交付时的改动范围（每项一行）：
 *   LocalStore            ← Room/SQLiteOpenHelper 实现（数据库模块）
 *   ImageRepository       ← 图片服务器客户端实现（服务器/图片模块）
 *   AdviceRepository      ← 后端 AI 代理客户端实现（大模型建议模块）
 *   TravelWindowEvaluator ← 出行窗口规则实现（创新模块）
 *
 * UI 与 Repository 只依赖接口，因此这些替换不需要改动任何页面代码。
 */
class AppGraph(
    val localStore: LocalStore = InMemoryLocalStore(),
    val httpClient: HttpJsonClient = HttpJsonClient(),
    val imageRepository: ImageRepository = UnconfiguredImageRepository(),
    val adviceRepository: AdviceRepository = BackendAdviceRepository(BuildConfig.ADVICE_API_URL),
    val travelWindowEvaluator: TravelWindowEvaluator = TravelWindowRules(),
) {

    private val gateway = OpenMeteoGateway(httpClient)

    val cityRepository = CityRepository(store = localStore, searchGateway = gateway)

    val weatherRepository = WeatherRepository(gateway = gateway, store = localStore)

    /** 首次安装默认查看杭州；用户主动清空城市后不再自动添加。 */
    suspend fun initializeCities(preferences: android.content.SharedPreferences): com.example.weather_app.core.AppResult<Unit> {
        if (preferences.getBoolean("initial_city_ready", false)) return com.example.weather_app.core.AppResult.Success(Unit)
        when (val cities = localStore.readCities()) {
            is com.example.weather_app.core.AppResult.Failure -> return cities
            is com.example.weather_app.core.AppResult.Success -> if (cities.value.isEmpty()) {
                val result = cityRepository.addCity(com.example.weather_app.model.CityRef(
                    provider = "openmeteo", providerCityId = "1808926", name = "杭州",
                    adminArea = "浙江", countryCode = "CN", latitude = 30.29, longitude = 120.16,
                    timezone = "Asia/Shanghai",
                ))
                if (result is com.example.weather_app.core.AppResult.Failure) return result
            }
        }
        preferences.edit().putBoolean("initial_city_ready", true).apply()
        return com.example.weather_app.core.AppResult.Success(Unit)
    }

    companion object {
        fun production(context: android.content.Context): AppGraph = AppGraph(
            localStore = com.example.weather_app.feature.SQLiteLocalStore(context),
            imageRepository = com.example.weather_app.feature.ConfiguredImageRepository(context.applicationContext),
        )
    }
}
