package com.example.weather_app

import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import com.example.weather_app.core.valueOrNull
import com.example.weather_app.data.local.InMemoryLocalStore
import com.example.weather_app.data.remote.CitySearchGateway
import com.example.weather_app.data.repo.AddCityResult
import com.example.weather_app.data.repo.CityRepository
import com.example.weather_app.model.CityRef
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 城市管理（API-009—013 / FR-004—007）：判重、上限、删除后选择一致性。 */
class CityRepositoryTest {

    private fun city(id: String, name: String = "杭州", admin: String? = "浙江"): CityRef = CityRef(
        provider = "openmeteo",
        providerCityId = id,
        name = name,
        adminArea = admin,
        countryCode = "CN",
        latitude = 30.0,
        longitude = 120.0,
        timezone = "Asia/Shanghai",
    )

    private class FakeSearchGateway(var results: List<CityRef> = emptyList()) : CitySearchGateway {
        override suspend fun searchCityRefs(keyword: String, count: Int): AppResult<List<CityRef>> =
            AppResult.Success(results)
    }

    @Test
    fun addingSameCandidateTwiceKeepsSingleRow() = runBlocking {
        val store = InMemoryLocalStore()
        val repository = CityRepository(store, FakeSearchGateway())
        val candidate = city("1808926")

        assertEquals(AddCityResult.Added, (repository.addCity(candidate) as AppResult.Success).value)
        assertEquals(AddCityResult.AlreadyExists, (repository.addCity(candidate) as AppResult.Success).value)
        assertEquals(1, store.readCities().valueOrNull()?.size)
    }

    @Test
    fun sameNameDifferentAdminAreaCanCoexist() = runBlocking {
        val store = InMemoryLocalStore()
        val repository = CityRepository(store, FakeSearchGateway())

        repository.addCity(city("1", "杭州", "浙江"))
        repository.addCity(city("2", "杭州", "广东"))

        val stored = store.readCities().valueOrNull().orEmpty()
        assertEquals(2, stored.size)
        assertEquals(listOf("1", "2"), stored.map { it.providerCityId })
    }

    @Test
    fun cityLimitIsEnforced() = runBlocking {
        val store = InMemoryLocalStore()
        val repository = CityRepository(store, FakeSearchGateway())
        repeat(CityRepository.MAX_CITIES) { index ->
            assertTrue(repository.addCity(city("id-$index")) is AppResult.Success)
        }

        val overflow = repository.addCity(city("id-overflow"))
        assertTrue(overflow is AppResult.Failure)
        assertEquals(AppError.LimitReached, (overflow as AppResult.Failure).error)
        assertEquals(CityRepository.MAX_CITIES, store.readCities().valueOrNull()?.size)
    }

    @Test
    fun removingCurrentCityFallsBackToFirstRemaining() = runBlocking {
        val store = InMemoryLocalStore()
        val repository = CityRepository(store, FakeSearchGateway())
        repository.addCity(city("a"))
        repository.addCity(city("b"))
        repository.selectCity("b")

        repository.removeCity("b")

        val startup = (repository.resolveStartupCity() as AppResult.Success).value
        assertNotNull(startup)
        assertEquals("a", startup?.providerCityId)
    }

    @Test
    fun removingUnknownCityIsIdempotentSuccess() = runBlocking {
        val repository = CityRepository(InMemoryLocalStore(), FakeSearchGateway())
        assertTrue(repository.removeCity("not-exist") is AppResult.Success)
    }

    @Test
    fun selectingUnknownCityFails() = runBlocking {
        val repository = CityRepository(InMemoryLocalStore(), FakeSearchGateway())
        val result = repository.selectCity("missing")
        assertTrue(result is AppResult.Failure)
        assertEquals(AppError.InvalidCity, (result as AppResult.Failure).error)
    }

    @Test
    fun startupOnEmptyStoreReturnsNull() = runBlocking {
        val repository = CityRepository(InMemoryLocalStore(), FakeSearchGateway())
        val startup = repository.resolveStartupCity() as AppResult.Success
        assertEquals(null, startup.value)
    }
}
