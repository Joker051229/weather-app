package com.example.weather_app

import androidx.test.platform.app.InstrumentationRegistry
import com.example.weather_app.core.valueOrNull
import com.example.weather_app.data.local.SQLiteLocalStore
import com.example.weather_app.model.CityRef
import com.example.weather_app.model.WeatherSnapshot
import com.example.weather_app.model.CurrentConditions
import com.example.weather_app.model.HourlyDetail
import com.example.weather_app.model.DailyForecast
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** Persistence is observed only through LocalStore, including after closing its connection. */
class SQLiteLocalStoreTest {
    @Test fun nonFiniteWeatherReturnsFailureAndDoesNotWriteHistory() = runBlocking<Unit> {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="invalid-weather-test.db";context.deleteDatabase(name)
        val city=CityRef("openmeteo","1","杭州",latitude=30.0,longitude=120.0,timezone="Asia/Shanghai")
        val now=System.currentTimeMillis()
        SQLiteLocalStore(context,name).use { store ->
            store.insertCity(city,0)
            val result=store.saveSnapshot(WeatherSnapshot("nan",city,CurrentConditions(Double.NaN,observedAt=now),
                fetchedAt=now,currentExpiresAt=now+1_800_000,forecastExpiresAt=now+10_800_000),true)
            assertEquals(com.example.weather_app.core.AppError.InvalidPayload,(result as? com.example.weather_app.core.AppResult.Failure)?.error)
            assertEquals(emptyList<com.example.weather_app.model.QueryHistory>(),store.readHistory().valueOrNull())
        };context.deleteDatabase(name)
    }
    @Test fun duplicateCityIsReportedWithoutReplacingTheSavedCity() = runBlocking<Unit> {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="duplicate-test.db";context.deleteDatabase(name)
        val city=CityRef("openmeteo","1","杭州",latitude=30.0,longitude=120.0,timezone="Asia/Shanghai")
        SQLiteLocalStore(context,name).use { store ->
            store.insertCity(city,0)
            val result=store.insertCity(city.copy(name="不可覆盖"),1)
            assertEquals(com.example.weather_app.core.AppError.Duplicate,(result as? com.example.weather_app.core.AppResult.Failure)?.error)
            assertEquals(listOf(city),store.readCities().valueOrNull())
        };context.deleteDatabase(name)
    }
    @Test fun snapshotForUnknownCityFailsWithoutLeavingCacheOrHistory() = runBlocking<Unit> {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="rollback-test.db";context.deleteDatabase(name)
        val city=CityRef("openmeteo","missing","杭州",latitude=30.0,longitude=120.0,timezone="Asia/Shanghai")
        val now=System.currentTimeMillis()
        SQLiteLocalStore(context,name).use { store ->
            val result=store.saveSnapshot(WeatherSnapshot("bad",city,fetchedAt=now,currentExpiresAt=now+1_800_000,forecastExpiresAt=now+10_800_000),true)
            assertEquals(com.example.weather_app.core.AppError.Storage,(result as? com.example.weather_app.core.AppResult.Failure)?.error)
            assertEquals(null,store.readCache(city.id,now).valueOrNull())
            assertEquals(emptyList<com.example.weather_app.model.QueryHistory>(),store.readHistory().valueOrNull())
        };context.deleteDatabase(name)
    }
    @Test fun historyRetainsOnlyOneHundredRecentQueries() = runBlocking<Unit> {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="retention-test.db";context.deleteDatabase(name)
        val city=CityRef("openmeteo","1","杭州",latitude=30.0,longitude=120.0,timezone="Asia/Shanghai")
        val now=System.currentTimeMillis()
        SQLiteLocalStore(context,name).use { store ->
            store.insertCity(city,0)
            for(i in 0..100) {
                val t=now-(100-i)*660_000L
                store.saveSnapshot(WeatherSnapshot("h-$i",city,fetchedAt=t,currentExpiresAt=t+1_800_000,forecastExpiresAt=t+10_800_000),true)
            }
            store.saveSnapshot(WeatherSnapshot("old",city,fetchedAt=now-31L*86_400_000,currentExpiresAt=now,forecastExpiresAt=now),true)
            val history=store.readHistory(100).valueOrNull()!!
            assertEquals(100,history.size)
            assertEquals(now-99*660_000L,history.last().queriedAt)
            store.clear(com.example.weather_app.model.ClearScope.HISTORY)
            store.saveSnapshot(WeatherSnapshot("old-only",city,fetchedAt=now-31L*86_400_000,currentExpiresAt=now,forecastExpiresAt=now),true)
            assertEquals(emptyList<com.example.weather_app.model.QueryHistory>(),store.readHistory().valueOrNull())
        };context.deleteDatabase(name)
    }
    @Test fun preferencesSurviveReopeningAndInvalidInputDoesNotReplaceThem() = runBlocking<Unit> {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="settings-test.db";context.deleteDatabase(name)
        val prefs=com.example.weather_app.model.UserPreferences(12.0,25.0)
        SQLiteLocalStore(context,name).use { it.savePreferences(prefs) }
        SQLiteLocalStore(context,name).use {
            assertEquals(prefs,it.readPreferences().valueOrNull())
            it.savePreferences(prefs.copy(comfortableMinC=30.0))
            assertEquals(prefs,it.readPreferences().valueOrNull())
        };context.deleteDatabase(name)
    }
    @Test fun clearingWeatherKeepsCitiesAndHistoryAndPreferences() = runBlocking<Unit> {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="clear-test.db";context.deleteDatabase(name)
        val city=CityRef("openmeteo","1","杭州",latitude=30.0,longitude=120.0,timezone="Asia/Shanghai")
        val now=System.currentTimeMillis()
        SQLiteLocalStore(context,name).use { store ->
            store.insertCity(city,0)
            store.saveSnapshot(WeatherSnapshot("clear",city,fetchedAt=now,currentExpiresAt=now+1_800_000,forecastExpiresAt=now+10_800_000),true)
            store.clear(com.example.weather_app.model.ClearScope.CACHE)
            assertEquals(null,store.readCache(city.id,now).valueOrNull())
            assertEquals(listOf(city),store.readCities().valueOrNull())
            assertEquals(1,store.readHistory().valueOrNull()?.size)
            store.clear(com.example.weather_app.model.ClearScope.HISTORY)
            assertEquals(emptyList<com.example.weather_app.model.QueryHistory>(),store.readHistory().valueOrNull())
        };context.deleteDatabase(name)
    }
    @Test fun repeatedQueriesWithinTenMinutesReplaceTheHistoryEntry() = runBlocking<Unit> {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="history-test.db";context.deleteDatabase(name)
        val city=CityRef("openmeteo","1","杭州",latitude=30.0,longitude=120.0,timezone="Asia/Shanghai")
        val now=System.currentTimeMillis()
        SQLiteLocalStore(context,name).use { store ->
            store.insertCity(city,0)
            for(i in 0..1) store.saveSnapshot(WeatherSnapshot("history-$i",city,fetchedAt=now+i*60_000,
                currentExpiresAt=now+1_800_000,forecastExpiresAt=now+10_800_000),true)
            assertEquals(listOf(now+60_000),store.readHistory().valueOrNull()?.map{it.queriedAt})
            store.deleteCity(city.id)
            assertEquals(null,store.readHistory().valueOrNull()?.single()?.cityId)
            assertEquals(city,store.readHistory().valueOrNull()?.single()?.city)
        };context.deleteDatabase(name)
    }
    @Test fun offlineCacheExpiresWithoutChangingItsTimestamp() = runBlocking<Unit> {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="expiry-test.db";context.deleteDatabase(name)
        val city=CityRef("openmeteo","1","杭州",latitude=30.0,longitude=120.0,timezone="Asia/Shanghai")
        val s=WeatherSnapshot("ttl",city,fetchedAt=1000,currentExpiresAt=1_801_000,forecastExpiresAt=10_801_000)
        SQLiteLocalStore(context,name).use { store ->
            store.insertCity(city,0); store.saveSnapshot(s,false)
            assertEquals(com.example.weather_app.model.Freshness.STALE,store.readCache(city.id,1_801_001).valueOrNull()?.freshness)
            assertEquals(1000L,store.readCache(city.id,86_401_000).valueOrNull()?.snapshot?.fetchedAt)
            assertEquals(null,store.readCache(city.id,86_401_001).valueOrNull())
            assertEquals(null,store.readCache(city.id,999).valueOrNull())
        }
        context.deleteDatabase(name)
    }
    @Test fun queriedWeatherAndHistorySurviveReopening() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name="weather-test.db"
        context.deleteDatabase(name)
        val city=CityRef("openmeteo","1","杭州",latitude=30.0,longitude=120.0,timezone="Asia/Shanghai")
        val now=System.currentTimeMillis()
        val snapshot=WeatherSnapshot("snapshot-1",city,CurrentConditions(12.5,observedAt=now),
            hourly=listOf(HourlyDetail(now,12.5)),daily=listOf(DailyForecast("2026-12-15",10.0,18.0,sunshineHours=6.5,uvIndex=4.2)),
            fetchedAt=now,currentExpiresAt=now+1_800_000,forecastExpiresAt=now+10_800_000)
        SQLiteLocalStore(context,name).use { it.insertCity(city,0); it.saveSnapshot(snapshot,true) }
        SQLiteLocalStore(context,name).use {
            assertEquals(snapshot,it.readCache(city.id,now).valueOrNull()?.snapshot)
            assertEquals("snapshot-1",it.readCache(city.id,now).valueOrNull()?.snapshot?.snapshotId)
            assertEquals(city,it.readHistory().valueOrNull()?.single()?.city)
        }
        context.deleteDatabase(name)
    }
    @Test fun deletingSelectedCityPublishesAndPersistsFallback() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "deletion-test.db"
        context.deleteDatabase(name)
        val a = CityRef("openmeteo", "1", "杭州", latitude=30.0, longitude=120.0, timezone="Asia/Shanghai")
        val b = a.copy(providerCityId="2", name="上海")
        SQLiteLocalStore(context,name).use { store ->
            store.insertCity(a,0); store.insertCity(b,1)
            store.deleteCity(a.id)
            assertEquals(listOf(b),store.readCities().valueOrNull())
            assertEquals(b.id,store.readCurrentCityId().valueOrNull())
        }
        context.deleteDatabase(name)
    }
    @Test fun savedCityAndSelectionSurviveReopening() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "persistence-test.db"
        context.deleteDatabase(name)
        val city = CityRef("openmeteo", "1808926", "杭州", latitude = 30.27, longitude = 120.15, timezone = "Asia/Shanghai")
        SQLiteLocalStore(context, name).use { store -> store.insertCity(city, 0) }
        SQLiteLocalStore(context, name).use { reopened ->
            assertEquals(listOf(city), reopened.readCities().valueOrNull())
            assertEquals(city.id, reopened.readCurrentCityId().valueOrNull())
        }
        context.deleteDatabase(name)
        Unit
    }
}
