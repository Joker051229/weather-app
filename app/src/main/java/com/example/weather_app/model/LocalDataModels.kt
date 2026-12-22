package com.example.weather_app.model

/** 本地数据模型：QueryHistory 保存城市查询记录，ClearScope 区分清理缓存与历史。 */
data class QueryHistory(
    val id: Long = 0,
    val cityId: String?,
    val city: CityRef,
    val queriedAt: Long,
    val temperatureC: Double? = null,
    val source: String,
)

enum class ClearScope { CACHE, HISTORY }
