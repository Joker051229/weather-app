package com.example.weather_app

import com.example.weather_app.core.AppResult
import com.example.weather_app.core.getOrThrow
import com.example.weather_app.domain.TravelWindowRules
import com.example.weather_app.domain.evaluateSnapshot
import com.example.weather_app.model.CityRef
import com.example.weather_app.model.DailyForecast
import com.example.weather_app.model.HourlyDetail
import com.example.weather_app.model.UserPreferences
import com.example.weather_app.model.WeatherSnapshot
import org.junit.Assert.*
import org.junit.Test

class TravelWindowRulesTest {
    private val hour = 3_600_000L
    private val now = 12 * hour
    private val rules = TravelWindowRules()
    private val defaults = UserPreferences()
    private fun sample(index: Int, temp: Double? = 20.0, rain: Double? = 10.0, wind: Double? = 2.0) =
        HourlyDetail(now + index * hour, temp, precipitationProbabilityPercent = rain, windSpeedMps = wind)

    @Test fun strictRainAndWindLimitsAndMissingValuesSplitRuns() {
        val hours = listOf(sample(0, temp = 15.0), sample(1, temp = 28.0), sample(2, rain = 30.0),
            sample(3), sample(4, wind = 8.0), sample(5), sample(6, temp = null), sample(7), sample(8))
        val windows = rules.evaluate(hours.reversed(), defaults, now).getOrThrow()
        assertEquals(listOf(now to now + 2 * hour, now + 7 * hour to now + 9 * hour), windows.map { it.startMillis to it.endMillis })
    }

    @Test fun noInterpolationAcrossGapAndNoPastOrAfter24Hours() {
        val hours = listOf(sample(-1), sample(0), sample(2), sample(23), sample(24))
        assertTrue(rules.evaluate(hours, defaults, now).getOrThrow().isEmpty())
    }

    @Test fun picksFirstThreeWindowsAndRespectsChangedPreferences() {
        val hours = (0..11).map { sample(it, rain = if (it % 3 == 2) 40.0 else 0.0) }
        assertEquals(listOf(now, now + 3 * hour, now + 6 * hour),
            rules.evaluate(hours, defaults, now).getOrThrow().map { it.startMillis })
        assertTrue(rules.evaluate(hours, UserPreferences(21.0, 30.0), now).getOrThrow().isEmpty())
        assertTrue(rules.evaluate(hours, UserPreferences(30.0, 21.0), now) is AppResult.Failure)
    }

    @Test fun freshSnapshotFiltersNightAndPartialDaylightHoursAndCopiesIdentity() {
        val snapshot = snapshot((0..5).map { sample(it) })
        val match = rules.evaluateSnapshot(snapshot, defaults, now).getOrThrow().single()
        assertEquals(now + hour, match.startMillis)
        assertEquals(now + 3 * hour, match.endMillis)
        assertEquals(snapshot.snapshotId, match.snapshotId)
        assertTrue(rules.evaluateSnapshot(snapshot, defaults, snapshot.forecastExpiresAt) is AppResult.Failure)
        assertTrue(rules.evaluateSnapshot(snapshot.copy(daily = emptyList()), defaults, now) is AppResult.Failure)
    }

    @Test fun windowUsesPrecipitationReportedAtTheEndOfEachHour() {
        // First hour's probability is at sample 2. A dry sample at the
        // start of the window must not mask rain during the second hour.
        val samples = listOf(sample(1), sample(2), sample(3, rain = 70.0))
        assertTrue(rules.evaluateSnapshot(snapshot(samples), defaults, now).getOrThrow().isEmpty())
        assertTrue(rules.evaluateSnapshot(snapshot(samples.dropLast(1)), defaults, now).getOrThrow().isEmpty())

        // The first sample's rain fell before the proposed window.
        val dryWindow = listOf(sample(1, rain = 70.0), sample(2), sample(3))
        val match = rules.evaluateSnapshot(snapshot(dryWindow), defaults, now).getOrThrow().single()
        assertEquals(now + hour, match.startMillis)
        assertEquals(now + 3 * hour, match.endMillis)
    }

    private fun snapshot(hours: List<HourlyDetail>) = WeatherSnapshot(
        snapshotId = "snapshot-1",
        city = CityRef("test", "1", "City", latitude = 0.0, longitude = 0.0, timezone = "UTC"),
        hourly = hours,
        daily = listOf(DailyForecast("1970-01-01", sunriseMillis = now + hour / 2, sunsetMillis = now + 3 * hour + hour / 2)),
        fetchedAt = now,
        currentExpiresAt = now + hour,
        forecastExpiresAt = now + 3 * hour,
    )
}
