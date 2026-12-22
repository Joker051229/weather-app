package com.example.weather_app.data.repo

import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import com.example.weather_app.core.valueOrNull
import com.example.weather_app.data.local.LocalStore
import com.example.weather_app.data.remote.CitySearchGateway
import com.example.weather_app.model.CityRef
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class AddCityResult { Added, AlreadyExists }

sealed interface CurrentCityState {
    data object Loading : CurrentCityState
    data class Selected(val city: CityRef) : CurrentCityState
    data object Empty : CurrentCityState
    data class Failed(val error: AppError) : CurrentCityState
}

data class CityListState(
    val cities: List<CityRef> = emptyList(),
    val loading: Boolean = false,
    val error: AppError? = null,
)

/**
 * 城市管理（API-004 / 009—013，FR-001 / 004—007）。
 *
 * 负责：候选搜索、按 provider+providerCityId 判重、20 个上限、删除后选择一致性、
 * 当前城市持久化。不自己发天气请求，也不直连 DAO（只经 [LocalStore]）。
 */
class CityRepository(
    private val store: LocalStore,
    private val searchGateway: CitySearchGateway,
) {

    private val writeLock = Mutex()

    fun observeCities(): Flow<CityListState> = store.observeCities().map { CityListState(cities = it) }

    fun observeCurrentCity(): Flow<CurrentCityState> =
        combine(store.observeCities(), store.observeCurrentCityId()) { cities, currentId ->
            when {
                cities.isEmpty() -> CurrentCityState.Empty
                else -> {
                    val selected = cities.firstOrNull { it.id == currentId } ?: cities.first()
                    CurrentCityState.Selected(selected)
                }
            }
        }

    /** 城市搜索只返回候选项；点击添加后才写入关注列表。 */
    suspend fun searchCities(keyword: String): AppResult<List<CityRef>> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return AppResult.Success(emptyList())
        return when (val result = searchGateway.searchCityRefs(trimmed, MAX_CANDIDATES)) {
            is AppResult.Success -> AppResult.Success(
                result.value.distinctBy { it.id }.take(MAX_CANDIDATES),
            )
            is AppResult.Failure -> result
        }
    }

    /** 串行处理添加：验证城市、检查重复和数量上限，再保存到本地数据库。 */
    suspend fun addCity(city: CityRef): AppResult<AddCityResult> = writeLock.withLock {
        if (!city.isValid()) return@withLock AppResult.Failure(AppError.InvalidCity, city.id)
        val cities = store.readCities().valueOrNull().orEmpty()
        if (cities.any { it.id == city.id }) {
            return@withLock AppResult.Success(AddCityResult.AlreadyExists)
        }
        if (cities.size >= MAX_CITIES) {
            return@withLock AppResult.Failure(AppError.LimitReached, "最多 $MAX_CITIES 个城市")
        }
        when (store.insertCity(city, sortOrder = cities.size)) {
            is AppResult.Failure -> AppResult.Failure(AppError.Storage, "城市写入失败")
            is AppResult.Success -> AppResult.Success(AddCityResult.Added)
        }
    }

    /** 删除关注城市；当前城市的后续选择由本地存储和订阅状态协调。 */
    suspend fun removeCity(cityId: String): AppResult<Unit> = writeLock.withLock {
        val cities = store.readCities().valueOrNull().orEmpty()
        if (cities.none { it.id == cityId }) return@withLock AppResult.Success(Unit)
        store.deleteCity(cityId)
    }

    /** 保存当前城市 id；订阅者收到变化后重新加载该城市天气。 */
    suspend fun selectCity(cityId: String): AppResult<Unit> = writeLock.withLock {
        val cities = store.readCities().valueOrNull().orEmpty()
        if (cities.none { it.id == cityId }) {
            return@withLock AppResult.Failure(AppError.InvalidCity, cityId)
        }
        store.setCurrentCity(cityId)
    }

    /** FR-007：冷启动时若上次城市已失效，回落到排序首项；库为空返回 null。 */
    suspend fun resolveStartupCity(): AppResult<CityRef?> {
        val cities = store.readCities().valueOrNull().orEmpty()
        if (cities.isEmpty()) return AppResult.Success(null)
        val currentId = store.readCurrentCityId().valueOrNull()
        val selected = cities.firstOrNull { it.id == currentId } ?: cities.first()
        if (selected.id != currentId) store.setCurrentCity(selected.id)
        return AppResult.Success(selected)
    }

    companion object {
        const val MAX_CITIES = 20
        const val MAX_CANDIDATES = 32
    }
}
