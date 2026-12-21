package com.example.weather_app

import com.example.weather_app.core.getOrThrow
import com.example.weather_app.data.remote.OpenMeteoGateway
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChinaProvinceSearchTest {
    private val gateway = OpenMeteoGateway(geoUrl = "http://127.0.0.1:1/unused")

    @Test
    fun hunanAliasesReturnItsFourteenPrefecturesWithoutANetworkRequest() = runBlocking {
        val expected = setOf("长沙市", "株洲市", "湘潭市", "衡阳市", "邵阳市", "岳阳市", "常德市",
            "张家界市", "益阳市", "郴州市", "永州市", "怀化市", "娄底市", "湘西土家族苗族自治州")
        for (alias in listOf("湖南", "湖南省", "Hunan")) {
            val results = gateway.searchCityRefs(alias, 32).getOrThrow()
            assertEquals(14, results.size)
            assertEquals(expected, results.map { it.name }.toSet())
            assertTrue(results.all { it.adminArea == "湖南" && it.countryCode == "CN" })
            assertEquals("openmeteo:1815577", results.first().id)
        }
    }

    @Test
    fun compoundQueriesPreserveTheProvinceAndExistingCityIdentity() = runBlocking {
        for (query in listOf("湖南长沙", "湖南省长沙市", "长沙，湖南", "Hunan, Changsha")) {
            val result = gateway.searchCityRefs(query).getOrThrow().single()
            assertEquals("openmeteo:1815577", result.id)
            assertEquals("湖南", result.adminArea)
        }
        assertTrue(gateway.searchCityRefs("湖南杭州").getOrThrow().isEmpty())
    }

    @Test
    fun broadRegionsAndMunicipalitiesReturnTheirOwnCities() = runBlocking {
        val cities = gateway.searchCityRefs("广东省", 32).getOrThrow()
        assertEquals(21, cities.size)
        assertTrue(cities.all { it.adminArea == "广东" })
        assertEquals("重庆市", gateway.searchCityRefs("重庆").getOrThrow().single().name)
    }
}
