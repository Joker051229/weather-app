package com.example.weather_app.ui

/** 城市管理页面状态：关注列表、当前城市、搜索候选项、加载标记和操作消息。 */
data class CityUiState(
    val cities: List<com.example.weather_app.model.CityRef> = emptyList(),
    val currentId: String? = null,
    val query: String = "",
    val candidates: List<com.example.weather_app.model.CityRef> = emptyList(),
    val searching: Boolean = false,
    val searchError: String? = null,
    val message: String? = null,
    val savedIds: Set<String> = emptySet(),
    /** cityId → 缓存摘要（温度 · 状态 · 更新时间），无缓存则不含该键。 */
    val summaries: Map<String, String> = emptyMap(),
)
