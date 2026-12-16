package com.example.weather_app.ui

import com.example.weather_app.CityWeather
import com.example.weather_app.HourlyWeather
import com.example.weather_app.data.local.InMemoryLocalStore
import com.example.weather_app.data.local.LocalStore
import com.example.weather_app.data.remote.HttpJsonClient
import com.example.weather_app.data.remote.OpenMeteoGateway
import com.example.weather_app.data.repo.AdviceRepository
import com.example.weather_app.data.repo.BackendAdviceRepository
import com.example.weather_app.BuildConfig
import com.example.weather_app.data.repo.CityRepository
import com.example.weather_app.data.repo.ImageRepository
import com.example.weather_app.data.repo.RepositoryBackedWeatherDataSource
import com.example.weather_app.data.repo.UnconfiguredImageRepository
import com.example.weather_app.data.repo.WeatherRepository
import com.example.weather_app.data.repo.WeatherAlertRepository
import com.example.weather_app.domain.TravelWindowEvaluator
import com.example.weather_app.domain.UnavailableTravelWindowEvaluator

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
    val weatherAlertRepository: WeatherAlertRepository = WeatherAlertRepository(BuildConfig.ADVICE_API_URL),
    val travelWindowEvaluator: TravelWindowEvaluator = UnavailableTravelWindowEvaluator(),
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

    /** API-001 / API-002 兼容实现（旧签名，内部转调 Repository）。 */
    val legacyWeatherDataSource = RepositoryBackedWeatherDataSource(
        cityRepository = cityRepository,
        weatherRepository = weatherRepository,
    )

    companion object {
        fun production(context: android.content.Context): AppGraph = AppGraph(
            localStore = com.example.weather_app.data.local.SQLiteLocalStore(context),
            imageRepository = com.example.weather_app.data.repo.ConfiguredImageRepository(context.applicationContext),
        )
    }
}
