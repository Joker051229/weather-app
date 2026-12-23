package com.example.weather_app.feature

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.weather_app.HourlyWeather
import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import com.example.weather_app.core.flatMap
import com.example.weather_app.core.map
import com.example.weather_app.core.valueOrNull
import com.example.weather_app.forecast.WeatherCodes
import com.example.weather_app.forecast.WindScale
import com.example.weather_app.model.AirQuality
import com.example.weather_app.model.CachedWeather
import com.example.weather_app.model.CityRef
import com.example.weather_app.model.CurrentConditions
import com.example.weather_app.model.DailyForecast
import com.example.weather_app.model.DaySummary
import com.example.weather_app.model.ForecastViewData
import com.example.weather_app.model.Freshness
import com.example.weather_app.model.HourRange
import com.example.weather_app.model.HourlyDetail
import com.example.weather_app.model.WeatherSnapshot
import com.example.weather_app.ui.AppGraph
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 天气查询与状态：本功能的页面、处理和数据实现集中在本文件。
 * 讲解顺序：WeatherAppState.start() → loadWeather() → WeatherRepository → OpenMeteoGateway → HttpJsonClient。
 * 公共数据结构在 model/，页面切换在 ui/WeatherApp.kt；服务端仍独立运行。
 */

// ========================================================================
// 1. 天气状态与加载入口；城市操作回调
// ========================================================================

/**
 * 页面状态持有者（替代 MainActivity 内的零散 remember 状态）。
 *
 * 关键规则：
 * - 切城/刷新按 requestId 提交结果，慢响应不会覆盖新城市（FR-003）；
 * - 切城先清空异城视图，绝不把上一座城市的数值当本城（FR-006）；
 * - 手动刷新间隔 ≥10s；失败保留旧数据并提供重试（FR-003）；
 * - 配置变化由 Composable 侧 remember 保持，进程重建由 [com.example.weather_app.feature.LocalStore] 恢复（FR-007）。
 */
class WeatherAppState(
    private val graph: AppGraph,
    private val scope: CoroutineScope,
) {

    var cityUi by mutableStateOf(CityUiState())
        private set

    var weatherUi by mutableStateOf(WeatherUiState(phase = WeatherPhase.LOADING))
        private set

    var snapshot by mutableStateOf<WeatherSnapshot?>(null)
        private set

    private var started = false
    private var requestCounter = 0L
    private var activeRequest = 0L
    private var searchJob: Job? = null
    private var lastLoadCityId: String? = null
    private var lastLoadAt = 0L
    private var lastManualRefreshAt = 0L
    private var currentCity: CityRef? = null
    private var pendingCityId: String? = null
    private var selectionVersion = 0L

    fun start(preferences: android.content.SharedPreferences) {
        if (started) return
        started = true

        scope.launch {
            when (val result = graph.initializeCities(preferences)) {
                is AppResult.Success -> observeCityChanges()
                is AppResult.Failure -> weatherUi = WeatherUiState(
                    phase = WeatherPhase.ERROR,
                    error = result.error.defaultMessage,
                )
            }
        }
    }

    private fun observeCityChanges() {
        scope.launch {
            graph.cityRepository.observeCities().collect { listState ->
                cityUi = cityUi.copy(
                    cities = listState.cities,
                    savedIds = listState.cities.map { it.id }.toSet(),
                )
                refreshSummaries(listState.cities)
            }
        }

        scope.launch {
            graph.cityRepository.observeCurrentCity().collect { state ->
                when (state) {
                    is CurrentCityState.Selected -> {
                        if (pendingCityId == null) activateCity(state.city)
                    }

                    CurrentCityState.Empty -> {
                        cityUi = cityUi.copy(currentId = null)
                        currentCity = null
                        snapshot = null
                        weatherUi = WeatherUiState(phase = WeatherPhase.EMPTY)
                    }

                    CurrentCityState.Loading -> Unit
                    is CurrentCityState.Failed -> {
                        // 城市订阅失败：清掉旧城画面并允许重试（FR-006 / FR-003）。
                        snapshot = null
                        weatherUi = WeatherUiState(
                            phase = WeatherPhase.ERROR,
                            error = state.error.defaultMessage,
                            errorRetryable = state.error in AppError.retryableSet,
                        )
                    }
                }
            }
        }
    }

    private fun activateCity(city: CityRef) {
        cityUi = cityUi.copy(currentId = city.id)
        if (city.id == currentCity?.id) return
        currentCity = city
        snapshot = null
        weatherUi = WeatherUiState(phase = WeatherPhase.LOADING)
        loadWeather(city, force = false)
    }

    /** 搜索防抖与过期结果处理：用户连续输入时取消上次查询，只显示最新关键词的候选项。 */
    fun search(keyword: String) {
        cityUi = cityUi.copy(
            query = keyword,
            message = null,
            candidates = emptyList(),
            searchError = null,
            searching = keyword.isNotBlank(),
        )
        searchJob?.cancel()
        if (keyword.isBlank()) {
            cityUi = cityUi.copy(candidates = emptyList(), searching = false, searchError = null)
            return
        }
        searchJob = scope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            cityUi = cityUi.copy(searching = true, searchError = null)
            val result = graph.cityRepository.searchCities(keyword)
            // 关键词已变：本次结果作废，避免旧关键词候选覆盖新输入（取消只在下一个挂起点生效）。
            if (cityUi.query != keyword) return@launch
            when (result) {
                is AppResult.Success -> cityUi = cityUi.copy(candidates = result.value, searching = false)
                is AppResult.Failure -> cityUi = cityUi.copy(
                    candidates = emptyList(),
                    searching = false,
                    searchError = result.error.defaultMessage,
                )
            }
        }
    }

    fun clearMessage() {
        cityUi = cityUi.copy(message = null)
    }

    /** FR-006：城市列表展示「温度 · 状态 · 缓存时间」摘要，无缓存的城市不显示摘要。 */
    private suspend fun refreshSummaries(cities: List<CityRef>) {
        if (cities.isEmpty()) {
            cityUi = cityUi.copy(summaries = emptyMap())
            return
        }
        val summaries = LinkedHashMap<String, String>(cities.size)
        cities.forEach { city ->
            val cached = (graph.weatherRepository.readCached(city) as? AppResult.Success)?.value ?: return@forEach
            val current = cached.snapshot.current
            val parts = buildList {
                current?.temperatureC?.let { add("${it.roundToInt()}°") }
                current?.conditionText?.let { add(it) }
                add(formatTime(cached.snapshot.fetchedAt, city.timezone))
            }
            summaries[city.id] = parts.joinToString(" · ")
        }
        cityUi = cityUi.copy(summaries = summaries)
    }

    private fun formatTime(millis: Long, timezone: String): String {
        val zone = runCatching { java.time.ZoneId.of(timezone) }.getOrDefault(java.time.ZoneId.systemDefault())
        return java.time.Instant.ofEpochMilli(millis).atZone(zone)
            .format(java.time.format.DateTimeFormatter.ofPattern("M月d日 HH:mm"))
    }

    fun addCity(candidate: CityRef) {
        scope.launch {
            when (val result = graph.cityRepository.addCity(candidate)) {
                is AppResult.Success -> {
                    cityUi = when (result.value) {
                        AddCityResult.Added -> cityUi.copy(
                            query = "",
                            candidates = emptyList(),
                            message = "已添加 ${candidate.name}",
                        )

                        AddCityResult.AlreadyExists -> cityUi.copy(message = "${candidate.name} 已在列表中")
                    }
                    if (result.value == AddCityResult.Added) selectCity(candidate.id)
                }

                is AppResult.Failure -> cityUi = cityUi.copy(message = result.error.defaultMessage)
            }
        }
    }

    fun removeCity(cityId: String) {
        scope.launch {
            when (val result = graph.cityRepository.removeCity(cityId)) {
                is AppResult.Success -> cityUi = cityUi.copy(message = "已删除")
                is AppResult.Failure -> cityUi = cityUi.copy(message = result.error.defaultMessage)
            }
        }
    }

    fun selectCity(cityId: String) {
        if (pendingCityId == null && currentCity?.id == cityId) return
        val version = ++selectionVersion
        pendingCityId = cityId
        activeRequest = ++requestCounter
        currentCity = null
        snapshot = null
        weatherUi = WeatherUiState(phase = WeatherPhase.LOADING)
        scope.launch {
            val result = graph.cityRepository.selectCity(cityId)
            val latest = graph.cityRepository.resolveStartupCity().valueOrNull()
            if (version != selectionVersion) return@launch
            pendingCityId = null
            if (latest != null) {
                activateCity(latest)
            } else {
                weatherUi = WeatherUiState(phase = WeatherPhase.EMPTY)
                cityUi = cityUi.copy(currentId = null)
            }
            if (result is AppResult.Failure) cityUi = cityUi.copy(message = result.error.defaultMessage)
        }
    }

    fun refresh() {
        val city = currentCity ?: return
        val now = System.currentTimeMillis()
        if (now - lastManualRefreshAt < MANUAL_REFRESH_INTERVAL_MS) {
            // 提示走 weatherUi，它才在首页可见；cityUi.message 只在城市页渲染。
            weatherUi = weatherUi.copy(hint = "刷新过于频繁，请稍后再试")
            return
        }
        lastManualRefreshAt = now
        loadWeather(city, force = true)
    }

    fun retry() {
        val city = currentCity ?: return
        lastManualRefreshAt = 0L
        loadWeather(city, force = true)
    }

    /** 前台恢复时仅在当前天气缓存已过期后刷新，避免每次重组重复联网。 */
    fun refreshIfStale() {
        val city = currentCity ?: return
        val now = System.currentTimeMillis()
        if (weatherUi.phase == WeatherPhase.LOADING || weatherUi.refreshing) return
        if (now - lastLoadAt < LOAD_GUARD_MS) return
        val fetchedAt = snapshot?.fetchedAt ?: return
        if (now - fetchedAt >= WeatherSnapshot.CURRENT_TTL_MILLIS) {
            loadWeather(city, force = true)
        }
    }

    /** 趋势页数据：只在快照内部筛选，不重新联网。 */
    fun forecast(range: HourRange = HourRange.ALL): AppResult<com.example.weather_app.model.ForecastViewData> {
        val current = snapshot?.takeIf { it.city.id == currentCity?.id }
            ?: return AppResult.Failure(com.example.weather_app.core.AppError.CoverageMissing, "暂无快照")
        return graph.weatherRepository.forecastView(current, range)
    }

    /** 天气加载入口：记录请求版本，Repository 返回后只接受当前城市的最新结果。 */
    private fun loadWeather(city: CityRef, force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && snapshot?.city?.id == city.id && city.id == lastLoadCityId && now - lastLoadAt < LOAD_GUARD_MS) return

        val requestId = ++requestCounter
        activeRequest = requestId
        lastLoadCityId = city.id
        lastLoadAt = now

        // 刷新时保留同城旧值并标记 refreshing；首载才进入骨架态（FR-003）。
        val previous = weatherUi.home
        weatherUi = weatherUi.copy(
            phase = if (previous == null) WeatherPhase.LOADING else weatherUi.phase,
            refreshing = previous != null,
            home = previous,
            error = null,
            errorRetryable = false,
            hint = null,
        )

        scope.launch {
            val result = graph.weatherRepository.loadWeather(city, forceRefresh = force)
            if (requestId != activeRequest) return@launch // 旧请求作废，避免覆盖新城
            if (city.id != currentCity?.id) return@launch

            when (result) {
                is AppResult.Success -> {
                    snapshot = result.value.snapshot
                    weatherUi = WeatherUiState(
                        phase = WeatherPhase.READY,
                        home = HomeViewData.from(result.value.snapshot, result.value),
                        trendAvailable = result.value.snapshot.nextHourlyForecast().size >= 2,
                    )
                }

                is AppResult.Failure -> {
                    // 失败保留旧快照：仅在首载失败时进入全屏错误页，刷新失败退化为行内提示（FR-003）。
                    val kept = weatherUi.home
                    weatherUi = weatherUi.copy(
                        phase = if (kept == null) WeatherPhase.ERROR else weatherUi.phase,
                        refreshing = false,
                        error = result.detail?.let { "${result.error.defaultMessage}：$it" }
                            ?: result.error.defaultMessage,
                        errorRetryable = result.retryable,
                    )
                }
            }
        }
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 300L
        private const val MANUAL_REFRESH_INTERVAL_MS = 10_000L
        private const val LOAD_GUARD_MS = 3_000L
    }
}

// ========================================================================
// 2. 将天气快照转换为界面数据
// ========================================================================

/** 首页展示模型：缺失指标保持 null，由 UI 显示「暂无」，不用 0 当哨兵。 */
data class HomeViewData(
    val cityName: String,
    val adminHint: String?,
    val temperatureC: Int?,
    val condition: String,
    val feelsLikeC: Int?,
    val humidityPercent: Int?,
    val windLevel: Int?,
    val windSpeedMps: Double?,
    val pressureHpa: Int?,
    val highC: Int?,
    val lowC: Int?,
    val timezone: String,
    val hourly: List<HourlyWeather>,
    val hourlyConditions: Map<Long, String>,
    val days: List<DaySummary>,
    val source: String,
    val updatedLabel: String,
    val freshness: Freshness,
    val derivedNote: String?,
    val snapshotId: String,
    val isDay: Boolean?,
    val localSaveFailed: Boolean,
    val nativeHourly: List<HourlyWeather> = emptyList(),
) {
    companion object {
        fun from(snapshot: WeatherSnapshot, load: WeatherLoad): HomeViewData {
            val current = snapshot.current
            val upcoming = snapshot.nextHourlyForecast()
            val days = com.example.weather_app.feature.DailyForecastMapper.daySummaries(
                daily = snapshot.daily,
                timezone = snapshot.city.timezone,
                nowMillis = snapshot.fetchedAt,
            )
            val today = days.firstOrNull()
            return HomeViewData(
                cityName = snapshot.city.name,
                adminHint = snapshot.city.adminArea,
                temperatureC = current?.temperatureC?.roundToInt(),
                condition = current?.conditionText ?: "未知天气",
                feelsLikeC = current?.feelsLikeC?.roundToInt(),
                humidityPercent = current?.humidityPercent?.roundToInt(),
                windLevel = WindScale.beaufortLevel(current?.windSpeedMps),
                windSpeedMps = current?.windSpeedMps?.takeIf { it.isFinite() && it >= 0 },
                pressureHpa = current?.pressureHpa?.roundToInt(),
                highC = today?.maxC?.roundToInt(),
                lowC = today?.minC?.roundToInt(),
                timezone = snapshot.city.timezone,
                hourly = upcoming.map { HourlyWeather(it.timeMillis, requireNotNull(it.temperatureC).roundToInt()) },
                hourlyConditions = upcoming.mapNotNull { detail ->
                    detail.conditionCode?.let { code ->
                        detail.timeMillis to com.example.weather_app.forecast.WeatherCodes.of(code).text
                    }
                }.toMap(),
                days = days,
                source = snapshot.source,
                updatedLabel = formatTime(snapshot.fetchedAt, snapshot.city.timezone),
                freshness = load.freshness,
                derivedNote = null,
                snapshotId = snapshot.snapshotId,
                isDay = current?.isDay,
                localSaveFailed = load.localSaveFailed,
                nativeHourly = snapshot.hourly.mapNotNull { hour -> hour.temperatureC?.let { HourlyWeather(hour.timeMillis, it.roundToInt()) } },
            )
        }

        private fun formatTime(millis: Long, timezone: String): String {
            val pattern = SimpleDateFormat("M月d日 HH:mm", Locale.CHINA)
            runCatching { pattern.timeZone = TimeZone.getTimeZone(timezone) }
            return pattern.format(Date(millis))
        }
    }
}

enum class WeatherPhase { EMPTY, LOADING, READY, ERROR }

data class WeatherUiState(
    val phase: WeatherPhase = WeatherPhase.EMPTY,
    val home: HomeViewData? = null,
    val refreshing: Boolean = false,
    val error: String? = null,
    val errorRetryable: Boolean = false,
    val trendAvailable: Boolean = false,
    /** 非阻断提示（例如刷新过快），显示在首页来源行下方。 */
    val hint: String? = null,
)

// ========================================================================
// 3. 天气加载、缓存选择和趋势数据整理
// ========================================================================

data class WeatherLoad(
    val snapshot: WeatherSnapshot,
    val freshness: Freshness,
    val ageMillis: Long,
    val fromCache: Boolean,
    val localSaveFailed: Boolean = false,
)

/**
 * 天气查询与趋势（API-003 / 005—008，FR-002 / 003 / 008—010 / 012）。
 *
 * 负责：同城请求合并、缓存优先与降级、快照组装、25 点对齐、失败分类。
 * 不直连网络实现（经 [WeatherGateway]），不直连 DAO（经 [LocalStore]）。
 */
class WeatherRepository(
    private val gateway: WeatherGateway,
    private val store: LocalStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val lock = Mutex()
    private val inFlight = mutableMapOf<String, CompletableDeferred<AppResult<WeatherLoad>>>()

    /**
     * FR-003：同一城市并发的加载请求合并为一次网络访问，任何时刻后到的请求复用先到者结果；
     * forceRefresh=false 时优先返回仍在有效期内的缓存。
     */
    suspend fun loadWeather(city: CityRef, forceRefresh: Boolean = false): AppResult<WeatherLoad> {
        if (!city.isValid()) return AppResult.Failure(AppError.InvalidCity, city.id)

        var deferred: CompletableDeferred<AppResult<WeatherLoad>>? = null
        var isLeader = false
        lock.withLock {
            val existing = inFlight[city.id]
            if (existing == null) {
                deferred = CompletableDeferred()
                inFlight[city.id] = deferred!!
                isLeader = true
            } else {
                deferred = existing
            }
        }

        val own = deferred!!
        if (!isLeader) return own.await()

        val result = try {
            doLoad(city, forceRefresh)
        } catch (cancel: CancellationException) {
            own.complete(AppResult.Failure(AppError.Unavailable, "已取消"))
            throw cancel
        } catch (unexpected: Throwable) {
            own.complete(AppResult.Failure(AppError.Unavailable, unexpected.message))
            AppResult.Failure(AppError.Unavailable, unexpected.message)
        } finally {
            lock.withLock { inFlight.remove(city.id) }
        }

        own.complete(result)
        return result
    }

    suspend fun readCached(city: CityRef): AppResult<CachedWeather?> = store.readCache(city.id, clock())

    /** API-005：只在快照内部做区间筛选，不重复联网。 */
    fun forecastView(snapshot: WeatherSnapshot, range: HourRange = HourRange.ALL): AppResult<ForecastViewData> {
        val details = snapshot.nextHourlyForecast()
        if (details.size < 2) return AppResult.Failure(AppError.CoverageMissing, "逐小时预报覆盖不足")
        val start = maxOf(snapshot.fetchedAt, snapshot.current?.observedAt ?: snapshot.fetchedAt)
        val points = details.map { HourlyWeather(it.timeMillis, requireNotNull(it.temperatureC).roundToInt()) }
        val interval = (start + range.fromIndex * FORECAST_HOUR_MS)..(start + range.toIndex * FORECAST_HOUR_MS)
        val rangePoints = points.filter { it.timeMillis in interval }
        if (rangePoints.isEmpty()) return AppResult.Failure(AppError.InvalidRange, range.name)

        return AppResult.Success(
            ForecastViewData(
                allPoints = points,
                rangePoints = rangePoints,
                allDetails = details,
                rangeDetails = details.filter { it.timeMillis in interval },
                daily = snapshot.daily,
                startMillis = start,
                timezone = snapshot.city.timezone,
                derived = false,
                range = range,
            ),
        )
    }

    private suspend fun doLoad(city: CityRef, forceRefresh: Boolean): AppResult<WeatherLoad> {
        val now = clock()
        val cached = store.readCache(city.id, now).valueOrNull()?.takeIf { it.snapshot.city.id == city.id }

        if (!forceRefresh && cached != null && cached.freshness == Freshness.FRESH) {
            return AppResult.Success(WeatherLoad(cached.snapshot, Freshness.FRESH, cached.ageMillis, fromCache = true))
        }

        return when (val fetch = gateway.fetch(city)) {
            is AppResult.Failure -> {
                if (cached != null) {
                    // 网络失败时用仍在 24h 内的缓存降级，并保留原始抓取时间（FR-012）。
                    AppResult.Success(WeatherLoad(cached.snapshot, Freshness.STALE, cached.ageMillis, fromCache = true))
                } else {
                    fetch
                }
            }

            is AppResult.Success -> {
                val fetchedAt = clock()
                var snapshot = WeatherSnapshot(
                    snapshotId = "${city.id}#$fetchedAt",
                    city = city,
                    current = fetch.value.current,
                    hourly = fetch.value.hourly,
                    daily = fetch.value.daily,
                    airQuality = fetch.value.airQuality,
                    source = "open-meteo",
                    fetchedAt = fetchedAt,
                    currentExpiresAt = fetchedAt + WeatherSnapshot.CURRENT_TTL_MILLIS,
                    forecastExpiresAt = fetchedAt + WeatherSnapshot.FORECAST_TTL_MILLIS,
                )
                when (val aligned = HourlyAligner.align(snapshot)) {
                    is AppResult.Success -> snapshot = snapshot.copy(
                        alignedHourly = aligned.value.points,
                        derived = aligned.value.derived,
                    )
                    is AppResult.Failure -> Unit // 覆盖不足：趋势走 Unavailable 分支，天气本身仍可展示
                }

                // 缓存写失败不阻塞展示，但要在 UI 上提示「未保存」。
                val saved = store.saveSnapshot(snapshot, recordHistory = true)
                AppResult.Success(
                    WeatherLoad(
                        snapshot,
                        Freshness.FRESH,
                        ageMillis = 0,
                        fromCache = false,
                        localSaveFailed = saved is AppResult.Failure,
                    ),
                )
            }
        }
    }
}

// ========================================================================
// 4. 组装天气接口参数、解析天气与城市响应
// ========================================================================

/**
 * Open-Meteo 网关（需求 6.1 API-004/006/007/008）。
 *
 * 说明：
 * - 一次 /v1/forecast 同时取回当前、逐小时与逐日，减少刷新请求数；
 * - timeformat=unixtime（秒）→ 统一乘 1000 转毫秒，溢出由 Long 承载；
 * - wind_speed_unit=ms 显式声明单位，禁止把 km/h 当 m/s；
 * - current 使用 surface_pressure，UI 标签为「地面气压」；
 * - 供应商返回 200 不代表数据可信，结构/长度/数值范围仍需逐项校验。
 */
class OpenMeteoGateway(
    private val http: HttpJsonClient = HttpJsonClient(),
    private val airHttp: HttpJsonClient = HttpJsonClient(connectTimeoutMs = 3_000, readTimeoutMs = 3_000),
    private val forecastUrl: String = FORECAST_URL,
    private val airUrl: String = AIR_QUALITY_URL,
    private val geoUrl: String = GEO_URL,
) : CitySearchGateway, WeatherGateway {

    // 城市查询入口：先查本地省市目录，再按需要请求网络检索并去重排序。
    override suspend fun searchCityRefs(keyword: String, count: Int): AppResult<List<CityRef>> = coroutineScope {
        val trimmed = keyword.trim().replace('，', ',')
        if (trimmed.isEmpty()) return@coroutineScope AppResult.Success(emptyList())
        val region = ChinaCityDirectory.parse(trimmed)
        val limit = count.coerceIn(1, 32)
        if (region != null && (region.place.isEmpty() || region.cities.isNotEmpty() || region.exactCityElsewhere)) {
            return@coroutineScope AppResult.Success(region.cities.take(limit))
        }
        val name = region?.place ?: trimmed.substringBefore(',').trim()
        val qualifier = region?.province ?: trimmed.substringAfter(',', "").trim()
        val suffix = qualifier.takeIf { it.isNotBlank() }?.let { ",$it" }.orEmpty()
        val qualifiedName = "$name$suffix"
        // Two Chinese characters are treated as an exact name by Open-Meteo.
        // Search the official city spelling too, e.g. 长沙市 alongside 长沙.
        val chineseName = name.matches(Regex("[\\p{IsHan}]{2,8}"))
        val queries = if (chineseName && name.last() !in "市区县镇乡州旗") {
            listOf(qualifiedName, "${name}市$suffix")
        } else listOf(qualifiedName)
        val providerLimit = if (chineseName) limit else 100
        val responses = queries.map { query -> async {
            http.getJson(geoUrl, mapOf("name" to query, "count" to providerLimit.toString(), "language" to "zh", "format" to "json"))
        } }.awaitAll()
        val documents = responses.mapNotNull { (it as? AppResult.Success)?.value }
        if (documents.isEmpty()) return@coroutineScope responses.filterIsInstance<AppResult.Failure>().first()
        val matches = documents.flatMap(::parseCityRefs)
            .filter { region == null || region.contains(it.admin1, it.ref.countryCode) }
        fun sameName(place: PlaceMatch) = place.ref.name.removeSuffix("市").equals(name.removeSuffix("市"), true)
        val hasExactCity = chineseName && suffix.isEmpty() && matches.any { sameName(it) && it.rank >= 2 }
        AppResult.Success(matches
            .filterNot { hasExactCity && sameName(it) && it.rank == 0 }
            .distinctBy { it.ref.id }
            .sortedWith(compareByDescending<PlaceMatch> { it.rank >= 2 && (!chineseName || sameName(it)) }
                .thenByDescending { sameName(it) }
                .thenByDescending { it.rank }
                .thenByDescending { it.population })
            .take(limit)
            .map { it.ref })
    }

    // 天气查询入口：经纬度确定地点，current/hourly/daily 决定返回实时、逐小时和每日字段。
    override suspend fun fetch(city: CityRef, days: Int, horizonHours: Int): AppResult<WeatherFetch> = coroutineScope {
        if (!city.isValid()) return@coroutineScope AppResult.Failure(AppError.InvalidCity, city.id)

        val coordinates = mapOf("latitude" to city.latitude.toString(), "longitude" to city.longitude.toString())
        val air = async {
            val result = airHttp.getJson(airUrl, coordinates + mapOf("current" to "us_aqi,pm2_5", "timeformat" to "unixtime"))
            (result as? AppResult.Success)?.value?.optJSONObject("current")?.let(::parseAirQuality)
        }
        val response = http.getJson(
            baseUrl = forecastUrl,
            query = coordinates + mapOf(
                "current" to "temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m,surface_pressure,is_day,visibility",
                "hourly" to "temperature_2m,weather_code,precipitation_probability,wind_speed_10m",
                "daily" to "weather_code,temperature_2m_max,temperature_2m_min,sunshine_duration,uv_index_max,sunrise,sunset",
                "timezone" to city.timezone.ifBlank { "auto" },
                "temperature_unit" to "celsius",
                "wind_speed_unit" to "ms",
                "timeformat" to "unixtime",
                "forecast_days" to days.coerceIn(1, 16).toString(),
            ),
        )

        val weather = response.map { doc ->
            val zone = doc.optString("timezone").ifBlank { city.timezone }
            WeatherFetch(
                current = parseCurrent(doc.optJSONObject("current")),
                hourly = parseHourly(doc.optJSONObject("hourly")),
                daily = parseDaily(doc.optJSONObject("daily"), zone),
            )
        }.flatMap { fetch ->
            if (fetch.hourly.isEmpty() && fetch.current == null) {
                AppResult.Failure(AppError.InvalidPayload, "响应缺少 current 与 hourly")
            } else {
                AppResult.Success(fetch)
            }
        }
        when (weather) {
            is AppResult.Success -> AppResult.Success(weather.value.copy(airQuality = air.await()))
            is AppResult.Failure -> weather.also { air.cancel() }
        }
    }

    private fun parseAirQuality(obj: JSONObject): AirQuality? {
        val time = obj.optLong("time").takeIf { it in 1..Long.MAX_VALUE / 1000 } ?: return null
        val aqi = obj.doubleOrNull("us_aqi", 0.0)
        val pm = obj.doubleOrNull("pm2_5", 0.0)
        return if (aqi != null || pm != null) AirQuality(time * 1000, aqi, pm) else null
    }

    private data class PlaceMatch(val ref: CityRef, val rank: Int, val population: Long, val admin1: String)

    private fun parseCityRefs(doc: JSONObject): List<PlaceMatch> {
        val results = doc.optJSONArray("results") ?: return emptyList()
        return buildList {
            for (index in 0 until results.length()) {
                val item = results.optJSONObject(index) ?: continue
                val id = item.opt("id")?.toString()?.takeIf { it.isNotBlank() } ?: continue
                val name = item.optString("name").takeIf { it.isNotBlank() } ?: continue
                val latitude = item.optDouble("latitude", Double.NaN)
                val longitude = item.optDouble("longitude", Double.NaN)
                val type = item.optString("feature_code")
                val rank = when (type) {
                    "PPLC", "PPLA" -> 3
                    "PPLA2" -> 2
                    "PPLA3" -> 1
                    else -> 0
                }
                val region = (1..4).map { item.optString("admin$it") }
                    .filter { it.isNotBlank() && it != name }.distinct()
                val level = when (type) {
                    "PPLA4" -> "乡镇级"
                    "PPL", "PPLL", "PPLX" -> "同名地点"
                    else -> null
                }
                val ref = CityRef(
                    provider = PROVIDER,
                    providerCityId = id,
                    name = name,
                    adminArea = (region + listOfNotNull(level)).joinToString(" · ").takeIf { it.isNotBlank() },
                    countryCode = item.optString("country_code").takeIf { it.isNotBlank() },
                    latitude = latitude,
                    longitude = longitude,
                    timezone = item.optString("timezone").ifBlank { "UTC" },
                )
                if (ref.isValid()) add(PlaceMatch(ref, rank, item.optLong("population"), item.optString("admin1")))
            }
        }
    }

    private fun parseCurrent(obj: JSONObject?): CurrentConditions? {
        if (obj == null) return null
        val observedSeconds = obj.optLong("time", 0L)
        if (observedSeconds <= 0L) return null
        val code = obj.optInt("weather_code", Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE }
        return CurrentConditions(
            temperatureC = obj.doubleOrNull("temperature_2m", -100.0, 70.0),
            feelsLikeC = obj.doubleOrNull("apparent_temperature", -120.0, 90.0),
            humidityPercent = obj.doubleOrNull("relative_humidity_2m", 0.0, 100.0),
            windSpeedMps = obj.doubleOrNull("wind_speed_10m", 0.0, 150.0),
            pressureHpa = obj.doubleOrNull("surface_pressure", 800.0, 1200.0),
            conditionCode = code?.toString(),
            conditionText = code?.let { WeatherCodes.of(it).text },
            isDay = when (obj.optInt("is_day", -1)) { 0 -> false; 1 -> true; else -> null },
            observedAt = observedSeconds * 1000L,
            visibilityMeters = obj.doubleOrNull("visibility", 0.0),
        )
    }

    // 接口的 time、temperature_2m 等是平行数组：使用同一下标组合为一条 HourlyDetail。
    private fun parseHourly(obj: JSONObject?): List<HourlyDetail> {
        if (obj == null) return emptyList()
        val times = obj.optJSONArray("time") ?: return emptyList()
        val temps = obj.optJSONArray("temperature_2m")
        val codes = obj.optJSONArray("weather_code")
        val precip = obj.optJSONArray("precipitation_probability")
        val winds = obj.optJSONArray("wind_speed_10m")

        val lengths = listOfNotNull(temps?.length(), codes?.length(), precip?.length(), winds?.length())
        if (lengths.any { it < times.length() }) {
            // 平行数组长度不一致时拒绝整批数据（需求 6.1 异常规则）。
            return emptyList()
        }

        return buildList {
            for (index in 0 until times.length()) {
                val seconds = times.optLong(index, 0L)
                if (seconds <= 0L) continue
                add(
                    HourlyDetail(
                        timeMillis = seconds * 1000L,
                        temperatureC = temps?.doubleOrNull(index, -100.0, 70.0),
                        conditionCode = codes?.intOrNull(index)?.toString(),
                        precipitationProbabilityPercent = precip?.doubleOrNull(index, 0.0, 100.0),
                        windSpeedMps = winds?.doubleOrNull(index, 0.0, 150.0),
                    ),
                )
            }
        }
    }

    // 把每日最高/最低温、日照和紫外线等字段组装为 DailyForecast，供列表与详情共用。
    private fun parseDaily(obj: JSONObject?, zone: String): List<DailyForecast> {
        if (obj == null) return emptyList()
        val times = obj.optJSONArray("time") ?: return emptyList()
        val codes = obj.optJSONArray("weather_code")
        val maxes = obj.optJSONArray("temperature_2m_max")
        val mins = obj.optJSONArray("temperature_2m_min")
        val sunshine = obj.optJSONArray("sunshine_duration")
        val uv = obj.optJSONArray("uv_index_max")
        val sunrise = obj.optJSONArray("sunrise")
        val sunset = obj.optJSONArray("sunset")
        return buildList {
            for (index in 0 until times.length()) {
                val seconds = times.optLong(index, 0L)
                if (seconds <= 0L) continue
                val code = codes?.intOrNull(index)
                val min = mins?.doubleOrNull(index, -100.0, 70.0)
                val max = maxes?.doubleOrNull(index, -100.0, 70.0)
                if (min != null && max != null && min > max) continue
                add(
                    DailyForecast(
                        date = localIsoDate(seconds, zone),
                        minC = min,
                        maxC = max,
                        conditionCode = code?.toString(),
                        conditionText = code?.let { WeatherCodes.of(it).text },
                        sunshineHours = sunshine?.doubleOrNull(index)?.takeIf { it in 0.0..86400.0 }?.div(3600.0),
                        uvIndex = uv?.doubleOrNull(index)?.takeIf { it in 0.0..30.0 },
                        sunriseMillis = sunrise?.epochMillis(index),
                        sunsetMillis = sunset?.epochMillis(index),
                    ),
                )
            }
        }.distinctBy { it.date }.sortedBy { it.date }
    }

    private fun localIsoDate(epochSeconds: Long, zone: String): String {
        val zoneId = runCatching { ZoneId.of(zone) }.getOrDefault(ZoneId.of("UTC"))
        return Instant.ofEpochSecond(epochSeconds).atZone(zoneId).toLocalDate().toString()
    }

    companion object {
        const val PROVIDER = "openmeteo"
        private const val GEO_URL = "https://geocoding-api.open-meteo.com/v1/search"
        private const val FORECAST_URL = "https://api.open-meteo.com/v1/forecast"
        private const val AIR_QUALITY_URL = "https://air-quality-api.open-meteo.com/v1/air-quality"
    }
}

private fun JSONArray.epochMillis(index: Int): Long? =
    optLong(index, 0L).takeIf { it in 1..Long.MAX_VALUE / 1000 }?.times(1000L)

private fun JSONObject.doubleOrNull(key: String, min: Double? = null, max: Double? = null): Double? =
    if (!has(key) || isNull(key)) null else optDouble(key, Double.NaN).takeIf {
        it.isFinite() && (min == null || it >= min) && (max == null || it <= max)
    }

private fun JSONArray.doubleOrNull(index: Int, min: Double? = null, max: Double? = null): Double? =
    if (index >= length() || isNull(index)) null else optDouble(index, Double.NaN).takeIf {
        it.isFinite() && (min == null || it >= min) && (max == null || it <= max)
    }

private fun JSONArray.intOrNull(index: Int): Int? =
    if (index >= length() || isNull(index)) null else optInt(index, Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE }

// ========================================================================
// 5. 执行 GET 请求、解析 JSON 和处理网络错误
// ========================================================================

/**
 * 极简 HTTPS GET + JSON 客户端：只用 JDK 自带 HttpURLConnection 与 Android 自带 org.json，
 * 不引入新依赖，保证既有 AGP/Kotlin/Compose 版本可直接编译。
 * 若后续要换 Retrofit/OkHttp，只需替换本类实现，上层网关与 Repository 不变。
 *
 * 超时口径对齐需求 5.4：连接 10s、整体 15s。
 */
class HttpJsonClient(
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 15_000,
) {

    /** 将查询参数拼接成 URL → GET 请求 → 检查 HTTP 状态码 → 解析 JSONObject。 */
    suspend fun getJson(
        baseUrl: String,
        query: Map<String, String?>,
        headers: Map<String, String> = emptyMap(),
    ): AppResult<JSONObject> = withContext(Dispatchers.IO) {
        val url = buildUrl(baseUrl, query)
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                setRequestProperty("Accept", "application/json")
                headers.forEach { (key, value) -> setRequestProperty(key, value) }
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                val body = connection.errorStream?.bufferedReader()?.use { it.readText() }
                return@withContext AppResult.Failure(mapHttpError(status), body?.take(300))
            }
            val text = connection.inputStream.bufferedReader().use { it.readText() }
            if (text.isBlank()) {
                return@withContext AppResult.Failure(AppError.InvalidPayload, "响应为空")
            }
            AppResult.Success(JSONObject(text))
        } catch (timeout: SocketTimeoutException) {
            AppResult.Failure(AppError.Timeout, timeout.message)
        } catch (dns: UnknownHostException) {
            AppResult.Failure(AppError.Network, dns.message)
        } catch (io: IOException) {
            AppResult.Failure(AppError.Network, io.message)
        } catch (parse: org.json.JSONException) {
            AppResult.Failure(AppError.InvalidPayload, parse.message)
        } finally {
            connection?.disconnect()
        }
    }

    private fun buildUrl(baseUrl: String, query: Map<String, String?>): String {
        val filtered = query.filterValues { it != null && it.isNotBlank() }
        if (filtered.isEmpty()) return baseUrl
        val separator = if (baseUrl.contains('?')) '&' else '?'
        val encoded = filtered.entries.joinToString("&") { (key, value) ->
            "$key=${URLEncoder.encode(value!!, "UTF-8")}"
        }
        return "$baseUrl$separator$encoded"
    }

    companion object {
        fun mapHttpError(status: Int): AppError = when (status) {
            400, 422 -> AppError.InvalidInput
            401, 403 -> AppError.Auth
            404 -> AppError.NotFound
            408, 504 -> AppError.Timeout
            429 -> AppError.RateLimited
            in 500..599 -> AppError.Network
            else -> AppError.Network
        }
    }
}

// ========================================================================
// 6. 网络数据接口与返回结构
// ========================================================================

/** 城市候选搜索网关（API-004）。替换供应商只需新增实现并改 AppGraph 装配。 */
interface CitySearchGateway {
    suspend fun searchCityRefs(keyword: String, count: Int = 20): AppResult<List<CityRef>>
}

/** 一次取数结果：当前 + 逐小时 + 逐日，避免刷新时重复请求（需求 6.1 合并请求建议）。 */
data class WeatherFetch(
    val current: CurrentConditions?,
    val hourly: List<HourlyDetail>,
    val daily: List<DailyForecast>,
    val airQuality: AirQuality? = null,
)

/** 真实天气网关（API-006/007/008 的实现者）。 */
interface WeatherGateway {
    suspend fun fetch(city: CityRef, days: Int = 5, horizonHours: Int = 48): AppResult<WeatherFetch>
}
