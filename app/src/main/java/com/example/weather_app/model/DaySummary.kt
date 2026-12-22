package com.example.weather_app.model

/** 多日预报展示模型：UI 使用日期、天气和温度范围生成每日入口。 */
/** 日预报的展示行（UI 用）。缺失项保持 null，由 UI 显示「暂无」，不用 0 当哨兵。 */
data class DaySummary(
    val date: String,
    val label: String,
    val condition: String,
    val minC: Double?,
    val maxC: Double?,
)
