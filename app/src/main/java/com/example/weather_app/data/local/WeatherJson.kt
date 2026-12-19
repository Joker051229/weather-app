package com.example.weather_app.data.local

import com.example.weather_app.HourlyWeather
import com.example.weather_app.model.*
import org.json.JSONArray
import org.json.JSONObject

/** Versioned database payload codec; no provider DTOs or AI content are stored here. */
internal object WeatherJson {
    fun city(c:CityRef)=JSONObject().apply {
        put("provider",c.provider); put("providerCityId",c.providerCityId); put("name",c.name)
        put("adminArea",c.adminArea);put("countryCode",c.countryCode)
        put("latitude",c.latitude);put("longitude",c.longitude);put("timezone",c.timezone)
    }
    fun city(j:JSONObject)=CityRef(j.getString("provider"),j.getString("providerCityId"),j.getString("name"),
        j.optionalText("adminArea"),j.optionalText("countryCode"),j.getDouble("latitude"),j.getDouble("longitude"),j.getString("timezone"))
    private fun JSONObject.optionalText(k:String)=if(isNull(k)) null else getString(k)
    private fun JSONObject.number(k:String)=if(isNull(k)) null else getDouble(k)
    private fun JSONObject.longOrNull(k:String)=if(isNull(k)) null else getLong(k)
    private fun <T> array(items:List<T>, encode:(T)->JSONObject)=JSONArray().apply { items.forEach{put(encode(it))} }
    private fun <T> JSONArray.list(decode:(JSONObject)->T)=(0 until length()).map{decode(getJSONObject(it))}
    fun encode(s:WeatherSnapshot)=JSONObject().apply {
        put("snapshotId",s.snapshotId);put("city",city(s.city));put("source",s.source)
        put("fetchedAt",s.fetchedAt);put("currentExpiresAt",s.currentExpiresAt)
        put("forecastExpiresAt",s.forecastExpiresAt);put("derived",s.derived);put("schemaVersion",s.schemaVersion)
        s.current?.let { c -> put("current",JSONObject().apply {
            put("temperatureC",c.temperatureC);put("feelsLikeC",c.feelsLikeC);put("humidityPercent",c.humidityPercent)
            put("windSpeedMps",c.windSpeedMps);put("pressureHpa",c.pressureHpa)
            put("conditionCode",c.conditionCode);put("conditionText",c.conditionText);put("isDay",c.isDay);put("observedAt",c.observedAt)
            put("visibilityMeters",c.visibilityMeters)
        }) }
        s.airQuality?.let { air -> put("airQuality",JSONObject().apply {
            put("observedAt",air.observedAt);put("usAqi",air.usAqi);put("pm25",air.pm25)
        }) }
        put("hourly",array(s.hourly){ h -> JSONObject().apply {
            put("timeMillis",h.timeMillis);put("temperatureC",h.temperatureC);put("conditionCode",h.conditionCode)
            put("precipitationProbabilityPercent",h.precipitationProbabilityPercent);put("windSpeedMps",h.windSpeedMps)
        } })
        put("daily",array(s.daily){ d -> JSONObject().apply {
            put("date",d.date);put("minC",d.minC);put("maxC",d.maxC)
            put("conditionCode",d.conditionCode);put("conditionText",d.conditionText)
            put("sunshineHours",d.sunshineHours);put("uvIndex",d.uvIndex)
            put("sunriseMillis",d.sunriseMillis);put("sunsetMillis",d.sunsetMillis)
        } })
        s.alignedHourly?.let { put("alignedHourly",array(it){ h -> JSONObject().put("timeMillis",h.timeMillis).put("temperature",h.temperature) }) }
    }
    fun decode(j:JSONObject):WeatherSnapshot {
        val current=j.optJSONObject("current")?.let { c -> CurrentConditions(c.number("temperatureC"),c.number("feelsLikeC"),
            c.number("humidityPercent"),c.number("windSpeedMps"),c.number("pressureHpa"),c.optionalText("conditionCode"),
            c.optionalText("conditionText"),if (c.isNull("isDay")) null else c.optBoolean("isDay"),c.getLong("observedAt"),c.number("visibilityMeters")) }
        return WeatherSnapshot(j.getString("snapshotId"),city(j.getJSONObject("city")),current,
            j.getJSONArray("hourly").list{h->HourlyDetail(h.getLong("timeMillis"),h.number("temperatureC"),h.optionalText("conditionCode"),
                h.number("precipitationProbabilityPercent"),h.number("windSpeedMps"))},
            j.getJSONArray("daily").list{d->DailyForecast(d.getString("date"),d.number("minC"),d.number("maxC"),d.optionalText("conditionCode"),d.optionalText("conditionText"),d.number("sunshineHours"),d.number("uvIndex"),d.longOrNull("sunriseMillis"),d.longOrNull("sunsetMillis"))},
            j.optJSONArray("alignedHourly")?.list{HourlyWeather(it.getLong("timeMillis"),it.getInt("temperature"))},
            j.getString("source"),j.getLong("fetchedAt"),j.getLong("currentExpiresAt"),j.getLong("forecastExpiresAt"),
            j.getBoolean("derived"),j.getInt("schemaVersion"),
            j.optJSONObject("airQuality")?.let{AirQuality(it.getLong("observedAt"),it.number("usAqi"),it.number("pm25"))})
    }
}
