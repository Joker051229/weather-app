package com.example.weather_app.forecast

/**
 * 蒲福风级换算（公开固定规则）。风速单位必须是 m/s；
 * 供应商若返回 km/h，必须先在网关里换算，禁止把 km/h 数值直接当 m/s 显示。
 */
object WindScale {

    private val upperBounds = doubleArrayOf(
        0.2, 1.5, 3.3, 5.4, 7.9, 10.7, 13.8, 17.1, 20.7, 24.4, 28.4, 32.6,
    )

    /** 返回 0..12 级；风速缺失或为负时返回 null（UI 显示「暂无」）。 */
    fun beaufortLevel(windSpeedMps: Double?): Int? {
        val speed = windSpeedMps ?: return null
        if (!speed.isFinite() || speed < 0.0) return null
        upperBounds.forEachIndexed { index, bound ->
            if (speed <= bound) return index
        }
        return 12
    }

    fun kmhToMps(kmh: Double): Double = kmh / 3.6
}
