package com.example.weather_app.data.local

import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import com.example.weather_app.model.CachedWeather
import com.example.weather_app.model.CityRef
import com.example.weather_app.model.ClearScope
import com.example.weather_app.model.Freshness
import com.example.weather_app.model.QueryHistory
import com.example.weather_app.model.UserPreferences
import com.example.weather_app.model.WeatherSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 默认内存实现：让「城市管理 / 天气查询 / 趋势」在数据库模块交付前即可完整跑通。
 *
 * 它**不是** SQLite 交付物：进程退出即丢数据，不满足 FR-011/012/013。
 * 数据库负责人实现 [LocalStore] 后，在 AppGraph 中替换本类即可，无需改动其它文件。
 */
class InMemoryLocalStore : LocalStore {

    private val lock = Mutex()
    private val citiesFlow = MutableStateFlow<List<CityRef>>(emptyList())
    private val currentCityFlow = MutableStateFlow<String?>(null)
    private val snapshotsFlow = MutableStateFlow<Map<String, WeatherSnapshot>>(emptyMap())
    private val historyFlow = MutableStateFlow<List<QueryHistory>>(emptyList())
    private val preferencesFlow = MutableStateFlow(UserPreferences())

    override fun observeCities(): Flow<List<CityRef>> = citiesFlow

    override fun observeCurrentCityId(): Flow<String?> = currentCityFlow

    override suspend fun readCities(): AppResult<List<CityRef>> = AppResult.Success(citiesFlow.value)

    override suspend fun insertCity(city: CityRef, sortOrder: Int): AppResult<Unit> = lock.withLock {
        val existing = citiesFlow.value
        if (existing.any { it.id == city.id }) {
            return@withLock AppResult.Failure(AppError.Duplicate, city.id)
        }
        citiesFlow.value = existing + city
        if (currentCityFlow.value == null) currentCityFlow.value = city.id
        AppResult.Success(Unit)
    }

    override suspend fun deleteCity(cityId: String): AppResult<Unit> = lock.withLock {
        val remaining = citiesFlow.value.filterNot { it.id == cityId }
        citiesFlow.value = remaining
        if (currentCityFlow.value == cityId || currentCityFlow.value !in remaining.map { it.id }) {
            currentCityFlow.value = remaining.firstOrNull()?.id
        }
        AppResult.Success(Unit)
    }

    override suspend fun setCurrentCity(cityId: String?): AppResult<Unit> {
        if (cityId != null && citiesFlow.value.none { it.id == cityId }) {
            return AppResult.Failure(AppError.InvalidCity, cityId)
        }
        currentCityFlow.value = cityId
        return AppResult.Success(Unit)
    }

    override suspend fun readCurrentCityId(): AppResult<String?> = AppResult.Success(currentCityFlow.value)

    override suspend fun saveSnapshot(snapshot: WeatherSnapshot, recordHistory: Boolean): AppResult<Unit> =
        lock.withLock {
            snapshotsFlow.value = snapshotsFlow.value + (snapshot.city.id to snapshot)
            if (recordHistory) {
                val entry = QueryHistory(
                    cityId = snapshot.city.id,
                    city = snapshot.city,
                    queriedAt = snapshot.fetchedAt,
                    temperatureC = snapshot.current?.temperatureC,
                    source = snapshot.source,
                )
                val cutoff = snapshot.fetchedAt - HISTORY_RETENTION_MILLIS
                historyFlow.value = (listOf(entry) + historyFlow.value)
                    .filter { it.queriedAt >= cutoff }
                    .take(HISTORY_LIMIT)
            }
            AppResult.Success(Unit)
        }

    override suspend fun readCache(cityId: String, nowMillis: Long): AppResult<CachedWeather?> {
        val snapshot = snapshotsFlow.value[cityId] ?: return AppResult.Success(null)
        val age = nowMillis - snapshot.fetchedAt
        if (age > OFFLINE_MAX_AGE_MILLIS) return AppResult.Success(null)
        val freshness = if (age <= WeatherSnapshot.CURRENT_TTL_MILLIS) Freshness.FRESH else Freshness.STALE
        return AppResult.Success(CachedWeather(snapshot, age, freshness))
    }

    override suspend fun readPreferences(): AppResult<UserPreferences> = AppResult.Success(preferencesFlow.value)

    override suspend fun savePreferences(preferences: UserPreferences): AppResult<Unit> {
        preferencesFlow.value = preferences
        return AppResult.Success(Unit)
    }

    override suspend fun readHistory(limit: Int): AppResult<List<QueryHistory>> =
        AppResult.Success(historyFlow.value.take(limit.coerceIn(1, HISTORY_LIMIT)))

    override suspend fun clear(scope: ClearScope): AppResult<Unit> = lock.withLock {
        when (scope) {
            ClearScope.CACHE -> snapshotsFlow.value = emptyMap()
            ClearScope.HISTORY -> historyFlow.value = emptyList()
        }
        AppResult.Success(Unit)
    }

    private companion object {
        const val HISTORY_LIMIT = 100
        const val HISTORY_RETENTION_MILLIS = 30L * 24 * 60 * 60 * 1000
        /** 超过 24h 的缓存不再作为「当前天气」展示（FR-012）。 */
        const val OFFLINE_MAX_AGE_MILLIS = 24L * 60 * 60 * 1000
    }
}
