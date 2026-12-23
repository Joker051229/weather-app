package com.example.weather_app

/** 逐小时温度点：timeMillis 为毫秒时间戳，temperature 为显示用摄氏度整数。 */
data class HourlyWeather(val timeMillis: Long, val temperature: Int) {
    val hour: String
        get() = java.text.SimpleDateFormat("HH:mm", java.util.Locale.CHINA).format(java.util.Date(timeMillis))
    val dateTime: String
        get() = java.text.SimpleDateFormat("M月d日 HH:mm", java.util.Locale.CHINA).format(java.util.Date(timeMillis))
}
