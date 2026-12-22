package com.example.weather_app.data.remote

import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import com.example.weather_app.core.flatMap
import com.example.weather_app.core.map
import com.example.weather_app.forecast.WeatherCodes
import com.example.weather_app.model.CityRef
import com.example.weather_app.model.AirQuality
import com.example.weather_app.model.CurrentConditions
import com.example.weather_app.model.DailyForecast
import com.example.weather_app.model.HourlyDetail
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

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
