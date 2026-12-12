package com.example.weather_app.data.repo

import com.example.weather_app.WeatherDataSource
import com.example.weather_app.WeatherScreenData
import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import com.example.weather_app.core.valueOrNull
import com.example.weather_app.model.CityRef

/** 旧接口失败边界（需求 6.7 API-001 兼容策略）。 */
class WeatherDataException(
    val error: AppError,
    message: String? = null,
) : Exception(message ?: error.defaultMessage)

/**
 * API-001 / API-002 的新实现：签名不变，内部转调 Repository。
 *
 * 用途：
 * - 让既有 `WeatherApp` 之外的调用方（旧测试、演示页）继续以 `getWeather(cityName)` 取数；
 * - 同名城市出现多个候选时抛 [AppError.AmbiguousCity]，不做默认挑选；
 * - 真实服务不可用时抛分类错误，绝不静默回退 Demo。
 */
class RepositoryBackedWeatherDataSource(
    private val cityRepository: CityRepository,
    private val weatherRepository: WeatherRepository,
) : WeatherDataSource {

    private val resolvedLabels = mutableMapOf<String, CityRef>()

    override suspend fun getWeather(cityName: String): WeatherScreenData {
        val city = resolveCity(cityName)
        return when (val load = weatherRepository.loadWeather(city)) {
            is AppResult.Success -> LegacyMapper.toScreenData(load.value.snapshot)
                ?: throw WeatherDataException(AppError.CoverageMissing, "首页必需指标缺失")

            is AppResult.Failure -> throw WeatherDataException(load.error, load.detail)
        }
    }

    override suspend fun searchCities(keyword: String): List<String> =
        when (val result = cityRepository.searchCities(keyword)) {
            is AppResult.Success -> result.value.map { it.displayLabel }.also { labels ->
                result.value.forEachIndexed { index, city -> resolvedLabels[labels[index]] = city }
            }

            is AppResult.Failure -> throw WeatherDataException(result.error, result.detail)
        }

    /** 「城市·行政区·国家」标签或裸城市名 → 唯一 CityRef。 */
    suspend fun resolveCity(nameOrLabel: String): CityRef {
        resolvedLabels[nameOrLabel]?.let { return it }

        val keyword = nameOrLabel.substringBefore(" · ").trim()
        val candidates = when (val result = cityRepository.searchCities(keyword)) {
            is AppResult.Success -> result.value
            is AppResult.Failure -> throw WeatherDataException(result.error, result.detail)
        }
        if (candidates.isEmpty()) throw WeatherDataException(AppError.InvalidCity, nameOrLabel)

        val exact = candidates.filter { it.displayLabel == nameOrLabel }
        if (exact.size == 1) return exact.first().also { resolvedLabels[nameOrLabel] = it }

        val sameName = candidates.filter { it.name == keyword }
        return when {
            sameName.size == 1 -> sameName.first().also { resolvedLabels[nameOrLabel] = it }
            sameName.size > 1 -> throw WeatherDataException(AppError.AmbiguousCity, nameOrLabel)
            else -> candidates.first().also { resolvedLabels[nameOrLabel] = it }
        }
    }

    suspend fun loadSnapshot(nameOrLabel: String): AppResult<com.example.weather_app.model.WeatherSnapshot> {
        val city = try {
            resolveCity(nameOrLabel)
        } catch (exception: WeatherDataException) {
            return AppResult.Failure(exception.error, exception.message)
        }
        return weatherRepository.loadWeather(city).let { result ->
            when (result) {
                is AppResult.Success -> AppResult.Success(result.value.snapshot)
                is AppResult.Failure -> result
            }
        }
    }
}
