package com.example.weather_app.data.remote

import com.example.weather_app.core.AppResult
import com.example.weather_app.model.CityRef
import com.example.weather_app.model.CurrentConditions
import com.example.weather_app.model.DailyForecast
import com.example.weather_app.model.HourlyDetail
import com.example.weather_app.model.AirQuality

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
