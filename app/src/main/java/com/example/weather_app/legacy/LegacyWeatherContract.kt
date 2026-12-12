package com.example.weather_app

/**
 * 旧有契约（需求 6.7 API-001/002 与数据契约）——签名保持不变，仅供既有页面与测试使用。
 * 新代码请使用 model 包下的规范模型；两者之间的转换集中在 data/repo/LegacyMapper.kt。
 */

data class CityWeather(
    val name: String,
    val temperature: Int,
    val condition: String,
    val high: Int,
    val low: Int,
)

data class HourlyWeather(val timeMillis: Long, val temperature: Int) {
    val hour: String
        get() = java.text.SimpleDateFormat("HH:mm", java.util.Locale.CHINA).format(java.util.Date(timeMillis))
    val dateTime: String
        get() = java.text.SimpleDateFormat("M月d日 HH:mm", java.util.Locale.CHINA).format(java.util.Date(timeMillis))
}

internal fun demoHourlyForecast(nowMillis: Long, temperature: Int): List<HourlyWeather> =
    (0..24).map { index ->
        val change = when {
            index < 7 -> index / 2
            index < 17 -> 3 - (index - 7) / 2
            else -> -2 + (index - 17) / 2
        }
        HourlyWeather(nowMillis + index * 3_600_000L, temperature + change)
    }

data class WeatherScreenData(
    val city: CityWeather,
    val feelsLike: Int,
    val humidity: Int,
    val windLevel: Int,
    val pressure: Int,
    val hourlyForecast: List<HourlyWeather>,
    val dailyForecast: List<CityWeather>,
)

interface WeatherDataSource {
    suspend fun getWeather(cityName: String): WeatherScreenData
    suspend fun searchCities(keyword: String): List<String>
}

/**
 * 显式演示数据源。真实服务失效时绝不自动回退到这里（需求 5.3）；
 * 仅在演示模式或单元测试中显式注入。
 */
class DemoWeatherDataSource : WeatherDataSource {
    private val knownCities = listOf("杭州", "上海", "广州")

    override suspend fun getWeather(cityName: String): WeatherScreenData {
        val city = when (cityName) {
            "上海" -> CityWeather("上海", 24, "多云", 27, 20)
            "广州" -> CityWeather("广州", 30, "阵雨", 32, 25)
            else -> CityWeather(cityName, 26, "晴间多云", 29, 21)
        }
        return WeatherScreenData(
            city = city,
            feelsLike = city.temperature - 1,
            humidity = 58,
            windLevel = 2,
            pressure = 1013,
            hourlyForecast = demoHourlyForecast(System.currentTimeMillis(), city.temperature),
            dailyForecast = (0..4).map {
                CityWeather(
                    listOf("今天", "周四", "周五", "周六", "周日")[it],
                    city.temperature - it,
                    if (it == 2) "阵雨" else "晴间多云",
                    city.high - it,
                    city.low + it,
                )
            },
        )
    }

    override suspend fun searchCities(keyword: String): List<String> =
        knownCities.filter { it.contains(keyword.trim(), ignoreCase = true) }
}
