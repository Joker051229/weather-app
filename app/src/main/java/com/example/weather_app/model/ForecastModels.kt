package com.example.weather_app.model

import com.example.weather_app.HourlyWeather

/** 趋势展示模型：HourRange 表示查看范围，ForecastViewData 汇总图表和逐小时列表需要的数据。 */
enum class HourRange(val label: String, val fromIndex: Int, val toIndex: Int) {
    ALL("0—24 小时", 0, 24),
    NEXT_6H("0—6 小时", 0, 6),
    H6_TO_12("6—12 小时", 6, 12),
    H12_TO_24("12—24 小时", 12, 24),
}

data class ForecastViewData(
    val allPoints: List<HourlyWeather>,
    val rangePoints: List<HourlyWeather>,
    val allDetails: List<HourlyDetail>,
    val rangeDetails: List<HourlyDetail>,
    val daily: List<DailyForecast>,
    val startMillis: Long,
    val timezone: String,
    val derived: Boolean,
    val range: HourRange,
)
