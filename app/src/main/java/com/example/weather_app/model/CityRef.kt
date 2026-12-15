package com.example.weather_app.model

/**
 * 规范城市引用（需求 7.3）。id 由 provider + providerCityId 派生，
 * 显示名绝不作为主键；坐标使用 WGS84。
 */
data class CityRef(
    val provider: String,
    val providerCityId: String,
    val name: String,
    val adminArea: String? = null,
    val countryCode: String? = null,
    val latitude: Double,
    val longitude: Double,
    val timezone: String,
) {
    val id: String get() = "$provider:$providerCityId"

    /** 展示标签：名称 · 行政区 · 国家码，用于搜索候选与同名城消歧。 */
    val displayLabel: String
        get() = listOfNotNull(
            name,
            adminArea?.takeIf { it.isNotBlank() && it != name },
            countryCode?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")

    fun isValid(): Boolean =
        provider.isNotBlank() &&
            providerCityId.isNotBlank() &&
            name.isNotBlank() &&
            timezone.isNotBlank() &&
            latitude in -90.0..90.0 &&
            longitude in -180.0..180.0 &&
            latitude.isFinite() &&
            longitude.isFinite()

    /** 允许不同行政区同名城市并存，因此按 id 判重而不是按名字。 */
    fun sameIdentity(other: CityRef): Boolean = id == other.id
}
