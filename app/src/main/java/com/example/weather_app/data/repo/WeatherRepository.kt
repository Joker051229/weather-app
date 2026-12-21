package com.example.weather_app.data.repo

import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import com.example.weather_app.core.valueOrNull
import com.example.weather_app.data.local.LocalStore
import com.example.weather_app.data.remote.WeatherGateway
import com.example.weather_app.forecast.HourlyAligner
import com.example.weather_app.forecast.FORECAST_HOUR_MS
import com.example.weather_app.forecast.nextHourlyForecast
import com.example.weather_app.HourlyWeather
import kotlin.math.roundToInt
import com.example.weather_app.model.CachedWeather
import com.example.weather_app.model.CityRef
import com.example.weather_app.model.Freshness
import com.example.weather_app.model.ForecastViewData
import com.example.weather_app.model.HourRange
import com.example.weather_app.model.WeatherSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
