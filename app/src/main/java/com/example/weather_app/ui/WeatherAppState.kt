package com.example.weather_app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import com.example.weather_app.data.repo.AddCityResult
import com.example.weather_app.data.repo.CurrentCityState
import com.example.weather_app.core.valueOrNull
import com.example.weather_app.forecast.nextHourlyForecast
import com.example.weather_app.model.CityRef
import com.example.weather_app.model.HourRange
import com.example.weather_app.model.WeatherSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 页面状态持有者（替代 MainActivity 内的零散 remember 状态）。
 *
 * 关键规则：
 * - 切城/刷新按 requestId 提交结果，慢响应不会覆盖新城市（FR-003）；
 * - 切城先清空异城视图，绝不把上一座城市的数值当本城（FR-006）；
 * - 手动刷新间隔 ≥10s；失败保留旧数据并提供重试（FR-003）；
 * - 配置变化由 Composable 侧 remember 保持，进程重建由 [com.example.weather_app.data.local.LocalStore] 恢复（FR-007）。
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
