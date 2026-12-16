package com.example.weather_app

import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import com.example.weather_app.forecast.HourlyAligner
import com.example.weather_app.forecast.CanvasKind
import com.example.weather_app.forecast.WeatherCodes
import com.example.weather_app.forecast.WindScale
import com.example.weather_app.model.CityRef
import com.example.weather_app.model.CurrentConditions
import com.example.weather_app.model.HourRange
import com.example.weather_app.model.HourlyDetail
import com.example.weather_app.model.WeatherSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 纯逻辑单元测试：25 点对齐、风级换算、天气码映射、区间筛选。
 * 不依赖 Android 框架，可在 `:app:testDebugUnitTest` 直接运行。
 */
class HourlyAlignerTest {

    private val city = CityRef(
        provider = "openmeteo",
        providerCityId = "1808926",
        name = "杭州",
        adminArea = "浙江",
        countryCode = "CN",
        latitude = 30.29,
        longitude = 120.16,
        timezone = "Asia/Shanghai",
    )

    private val hour = 3_600_000L

    private fun snapshot(
        t0: Long,
        currentTemp: Double? = 20.0,
        samples: List<HourlyDetail>,
    ) = WeatherSnapshot(
        snapshotId = "snap-test",
        city = city,
        current = CurrentConditions(temperatureC = currentTemp, observedAt = t0),
        hourly = samples,
        fetchedAt = t0,
        currentExpiresAt = t0 + WeatherSnapshot.CURRENT_TTL_MILLIS,
        forecastExpiresAt = t0 + WeatherSnapshot.FORECAST_TTL_MILLIS,
    )

    /** 跨午夜场景：t0=23:35，原生样本落在整点，第 1..24 点必须靠插值补齐且步长精确 1 小时。 */
    @Test
    fun aligns25PointsAcrossMidnightWithInterpolation() {
        val t0 = 1_797_000_000_000L // 任意非整点毫秒时间戳
        val samples = (0..30).map { index ->
            HourlyDetail(timeMillis = t0 - hour / 2 + index * hour, temperatureC = 18.0 + index * 0.5)
        }
        val result = HourlyAligner.align(snapshot(t0, 19.5, samples))

        assertTrue(result is AppResult.Success)
        val aligned = (result as AppResult.Success).value

        assertEquals(HourlyAligner.POINT_COUNT, aligned.points.size)
        assertEquals(t0, aligned.points.first().timeMillis)
        assertEquals(20, aligned.points.first().temperature) // 四舍五入 19.5 → 20
        assertEquals(t0 + 24 * hour, aligned.points.last().timeMillis)

        aligned.points.zipWithNext().forEach { (a, b) ->
            assertEquals(hour, b.timeMillis - a.timeMillis)
        }
        assertTrue("存在插值时应标记 derived", aligned.derived)
        assertTrue(aligned.interpolatedCount > 0)
    }

    /** 上游只在整点给样本且刚好覆盖 25 个整点时，全部命中精确样本，不应标记为估算。 */
    @Test
    fun usesNativeSamplesWhenExactHoursAvailable() {
        val t0 = 1_797_000_000_000L / hour * hour
        val samples = (0..24).map { index ->
            HourlyDetail(timeMillis = t0 + index * hour, temperatureC = 10.0 + index)
        }
        val aligned = (HourlyAligner.align(snapshot(t0, 10.0, samples)) as AppResult.Success).value

        assertEquals(25, aligned.points.size)
        assertFalse(aligned.derived)
        assertEquals(0, aligned.interpolatedCount)
        assertEquals(10, aligned.points[0].temperature)
        assertEquals(11, aligned.points[1].temperature)
        assertEquals(34, aligned.points[24].temperature)
    }

    /** 覆盖不足（缺右边界）必须失败，不能补零或复制末值。 */
    @Test
    fun failsWhenRightBoundaryMissing() {
        val t0 = 1_797_000_000_000L
        val samples = (0..3).map { index -> HourlyDetail(timeMillis = t0 + index * hour, temperatureC = 15.0) }
        val result = HourlyAligner.align(snapshot(t0, 15.0, samples))

        assertTrue(result is AppResult.Failure)
        assertEquals(AppError.CoverageMissing, (result as AppResult.Failure).error)
    }

    /** 当前温度缺失 → CoverageMissing，不拿小时样本冒充观测。 */
    @Test
    fun failsWhenCurrentTemperatureMissing() {
        val t0 = 1_797_000_000_000L
        val samples = (0..30).map { index -> HourlyDetail(timeMillis = t0 + index * hour, temperatureC = 15.0) }
        val result = HourlyAligner.align(snapshot(t0, null, samples))

        assertTrue(result is AppResult.Failure)
        assertEquals(AppError.CoverageMissing, (result as AppResult.Failure).error)
    }

    /** 时间戳重复 → InvalidPayload。 */
    @Test
    fun rejectsDuplicateTimestamps() {
        val t0 = 1_797_000_000_000L
        val samples = listOf(
            HourlyDetail(t0, 10.0),
            HourlyDetail(t0, 11.0),
            HourlyDetail(t0 + hour, 12.0),
        )
        val result = HourlyAligner.align(snapshot(t0, 10.0, samples))

        assertTrue(result is AppResult.Failure)
        assertEquals(AppError.InvalidPayload, (result as AppResult.Failure).error)
    }

    @Test
    fun windScaleUsesBeaufortBoundaries() {
        assertNull(WindScale.beaufortLevel(null))
        assertNull(WindScale.beaufortLevel(-1.0))
        assertEquals(0, WindScale.beaufortLevel(0.1))
        assertEquals(1, WindScale.beaufortLevel(1.5))
        assertEquals(2, WindScale.beaufortLevel(3.3))
        assertEquals(3, WindScale.beaufortLevel(5.4))
        assertEquals(5, WindScale.beaufortLevel(10.7))
        assertEquals(12, WindScale.beaufortLevel(40.0))
        assertEquals(3.0, WindScale.kmhToMps(10.8), 0.001)
    }

    @Test
    fun unknownWeatherCodeDoesNotPretendToBeSunny() {
        assertEquals("未知天气", WeatherCodes.of(12345).text)
        assertEquals(CanvasKind.UNKNOWN, WeatherCodes.of(999).kind)
        assertEquals("中雨", WeatherCodes.of(63).text)
        assertEquals(CanvasKind.THUNDER, WeatherCodes.of(95).kind)
    }

    @Test
    fun rangeSliceKeepsTwentyFivePointsUntouched() {
        val t0 = 1_797_000_000_000L
        val samples = (0..30).map { index -> HourlyDetail(timeMillis = t0 + index * hour, temperatureC = 10.0 + index) }
        val points = (HourlyAligner.align(snapshot(t0, 10.0, samples)) as AppResult.Success).value.points

        val all = HourlyAligner.pointsOfRange(points, HourRange.ALL)
        val first6 = HourlyAligner.pointsOfRange(points, HourRange.NEXT_6H)
        val mid = HourlyAligner.pointsOfRange(points, HourRange.H6_TO_12)

        assertEquals(25, all.size)
        assertEquals(7, first6.size)
        assertEquals(7, mid.size)
        assertEquals(points[0].timeMillis, first6.first().timeMillis)
        assertEquals(points[6].timeMillis, first6.last().timeMillis)
        assertEquals(points[6].timeMillis, mid.first().timeMillis)
        assertEquals(points[12].timeMillis, mid.last().timeMillis)
    }
}
