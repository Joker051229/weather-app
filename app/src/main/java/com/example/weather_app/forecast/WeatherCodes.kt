package com.example.weather_app.forecast

/**
 * WMO 天气代码映射（Open-Meteo 使用 WMO 4677 子集）。
 * UI 的 Canvas 通过 [CanvasKind] 决定画太阳 / 云 / 雨 / 雪 / 雷，不依赖具体文案。
 */
enum class CanvasKind { CLEAR, PARTLY, CLOUDY, FOG, RAIN, SNOW, THUNDER, UNKNOWN }

object WeatherCodes {

    data class Condition(val text: String, val kind: CanvasKind, val precipitationProbabilityHint: Boolean = false)

    fun of(code: String?): Condition = of(code?.toIntOrNull())

    fun of(code: Int?): Condition = when (code) {
        0 -> Condition("晴", CanvasKind.CLEAR)
        1 -> Condition("晴间多云", CanvasKind.PARTLY)
        2 -> Condition("多云", CanvasKind.PARTLY)
        3 -> Condition("阴", CanvasKind.CLOUDY)
        45 -> Condition("雾", CanvasKind.FOG)
        48 -> Condition("雾凇", CanvasKind.FOG)
        51 -> Condition("小毛毛雨", CanvasKind.RAIN, true)
        53 -> Condition("毛毛雨", CanvasKind.RAIN, true)
        55 -> Condition("强毛毛雨", CanvasKind.RAIN, true)
        56 -> Condition("冻毛毛雨", CanvasKind.RAIN, true)
        57 -> Condition("强冻毛毛雨", CanvasKind.RAIN, true)
        61 -> Condition("小雨", CanvasKind.RAIN, true)
        63 -> Condition("中雨", CanvasKind.RAIN, true)
        65 -> Condition("大雨", CanvasKind.RAIN, true)
        66 -> Condition("冻雨", CanvasKind.RAIN, true)
        67 -> Condition("强冻雨", CanvasKind.RAIN, true)
        71 -> Condition("小雪", CanvasKind.SNOW, true)
        73 -> Condition("中雪", CanvasKind.SNOW, true)
        75 -> Condition("大雪", CanvasKind.SNOW, true)
        77 -> Condition("米雪", CanvasKind.SNOW, true)
        80 -> Condition("阵雨", CanvasKind.RAIN, true)
        81 -> Condition("强阵雨", CanvasKind.RAIN, true)
        82 -> Condition("暴雨", CanvasKind.RAIN, true)
        85 -> Condition("阵雪", CanvasKind.SNOW, true)
        86 -> Condition("强阵雪", CanvasKind.SNOW, true)
        95 -> Condition("雷阵雨", CanvasKind.THUNDER, true)
        96 -> Condition("雷阵雨伴冰雹", CanvasKind.THUNDER, true)
        99 -> Condition("强雷暴伴冰雹", CanvasKind.THUNDER, true)
        else -> Condition("未知天气", CanvasKind.UNKNOWN)
    }

    /** 旧页面用文字判断天气类型，这里给出兼容文案（含「晴 / 云 / 阴 / 雨 / 雪 / 雷」关键字）。 */
    fun legacyText(code: String?): String = of(code).text

    fun isPrecipitation(kind: CanvasKind): Boolean =
        kind == CanvasKind.RAIN || kind == CanvasKind.SNOW || kind == CanvasKind.THUNDER
}
