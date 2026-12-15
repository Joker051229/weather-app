package com.example.weather_app.data.local

import com.example.weather_app.core.AppResult
import com.example.weather_app.model.CachedWeather
import com.example.weather_app.model.CityRef
import com.example.weather_app.model.ClearScope
import com.example.weather_app.model.QueryHistory
import com.example.weather_app.model.UserPreferences
import com.example.weather_app.model.WeatherSnapshot
import kotlinx.coroutines.flow.Flow

/**
 * ============================================================================
 * 队友接口：SQLite 本地存储（需求 6.4 API-014—016 / 023 / 025—027，FR-011—013）
 * ============================================================================
 * 责任人：SQLite 数据库模块（Room 或 SQLiteOpenHelper 均可）。
 *
 * 约定：
 * - 这是唯一允许被 City/Weather/Innovation 依赖的本地存储契约；其他模块不得直连 DAO。
 * - 表名与 SQL 由数据库负责人维护（weather_app.db / v1，cities、weather_cache、
 *   query_history、user_settings）。
 * - 所有写操作在事务内完成；失败返回 AppResult.Failure(AppError.Storage) 并回滚。
 * - 本接口只有 suspend（一次性 IO）与 Flow（订阅），不发任何网络请求。
 * - 实现类放在 data/local/ 下，并在 ui/AppGraph.kt 里替换 [InMemoryLocalStore] 一行即可
 *   全量接管，UI 与 Repository 无需改动。
 *
 * 与需求编号的对应：
 *   observeCities            → API-010（替代内存列表持有）
 *   insertCity               → API-016
 *   deleteCity               → API-023
 *   setCurrentCity           → API-012 的持久化部分
 *   saveSnapshot             → API-014（写缓存 + 可选写查询历史，同一事务）
 *   readCache                → API-015（返回 age/freshness）
 *   readPreferences/save     → API-025
 *   readHistory              → API-026
 *   clear                    → API-027（只允许 CACHE / HISTORY）
 */
interface LocalStore {

    fun observeCities(): Flow<List<CityRef>>

    fun observeCurrentCityId(): Flow<String?>

    suspend fun readCities(): AppResult<List<CityRef>>

    suspend fun insertCity(city: CityRef, sortOrder: Int): AppResult<Unit>

    suspend fun deleteCity(cityId: String): AppResult<Unit>

    suspend fun setCurrentCity(cityId: String?): AppResult<Unit>

    suspend fun readCurrentCityId(): AppResult<String?>

    suspend fun saveSnapshot(snapshot: WeatherSnapshot, recordHistory: Boolean): AppResult<Unit>

    suspend fun readCache(cityId: String, nowMillis: Long): AppResult<CachedWeather?>

    suspend fun readPreferences(): AppResult<UserPreferences>

    suspend fun savePreferences(preferences: UserPreferences): AppResult<Unit>

    suspend fun readHistory(limit: Int = 100): AppResult<List<QueryHistory>>

    suspend fun clear(scope: ClearScope): AppResult<Unit>
}
