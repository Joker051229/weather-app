package com.example.weather_app

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.example.weather_app.core.getOrThrow
import com.example.weather_app.data.local.SQLiteLocalStore
import com.example.weather_app.ui.AppGraph
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupCityTest {
    @Test
    fun firstLaunchSeedsWeatherCityAndLaterLaunchesPreserveUserChoices() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = "startup-city-test.db"
        val preferences = context.getSharedPreferences("startup-city-test", Context.MODE_PRIVATE)
        context.deleteDatabase(database)
        preferences.edit().clear().commit()
        try {
            SQLiteLocalStore(context, database).use { store ->
                val graph = AppGraph(localStore = store)
                graph.initializeCities(preferences).getOrThrow()
                val defaultCity = store.readCities().getOrThrow().single()
                assertEquals("杭州", defaultCity.name)
                assertEquals(defaultCity.id, store.readCurrentCityId().getOrThrow())

                val selected = defaultCity.copy(providerCityId = "1796236", name = "上海", adminArea = "上海",
                    latitude = 31.23, longitude = 121.47)
                graph.cityRepository.addCity(selected).getOrThrow()
                graph.cityRepository.selectCity(selected.id).getOrThrow()
            }
            SQLiteLocalStore(context, database).use { store ->
                val graph = AppGraph(localStore = store)
                graph.initializeCities(preferences).getOrThrow()
                assertEquals(2, store.readCities().getOrThrow().size)
                assertEquals("上海", graph.cityRepository.resolveStartupCity().getOrThrow()?.name)
                // 兼容升级前已保存城市、但首次启动标志尚不存在的情况。
                preferences.edit().clear().commit()
                graph.initializeCities(preferences).getOrThrow()
                assertEquals(2, store.readCities().getOrThrow().size)
                assertEquals("上海", graph.cityRepository.resolveStartupCity().getOrThrow()?.name)
                store.readCities().getOrThrow().forEach { graph.cityRepository.removeCity(it.id).getOrThrow() }
            }
            SQLiteLocalStore(context, database).use { store ->
                AppGraph(localStore = store).initializeCities(preferences).getOrThrow()
                assertTrue(store.readCities().getOrThrow().isEmpty())
            }
        } finally {
            context.deleteDatabase(database)
            preferences.edit().clear().commit()
        }
    }
}
