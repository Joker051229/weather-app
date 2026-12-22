package com.example.weather_app.model

/** 出行窗口模型：TravelWindow 描述连续适宜出行的时段，UserPreferences 保存舒适温度范围。 */
data class TravelWindow(
    val startMillis: Long,
    val endMillis: Long,
    val reason: String,
    val snapshotId: String,
)

data class UserPreferences(
    val comfortableMinC: Double = 15.0,
    val comfortableMaxC: Double = 28.0,
    val currentCityId: String? = null,
)
