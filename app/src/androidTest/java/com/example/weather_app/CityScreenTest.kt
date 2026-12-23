package com.example.weather_app

import com.example.weather_app.feature.CityScreen

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.example.weather_app.model.CityRef
import com.example.weather_app.ui.AppGraph
import com.example.weather_app.feature.CityUiState
import com.example.weather_app.feature.WeatherAppState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CityScreenTest {
    @get:Rule val compose = createComposeRule()

    private val city = CityRef("openmeteo", "1", "长沙", "湖南", "CN", 28.2, 112.9, "Asia/Shanghai")

    @Test
    fun typingHunanShowsProvinceCitiesAndSelectsTheRealChangsha() {
        var added: CityRef? = null
        compose.setContent {
            val scope = rememberCoroutineScope()
            val state = remember { WeatherAppState(AppGraph(), scope) }
            MaterialTheme {
                CityScreen(state.cityUi, state::search, { added = it }, {}, {}, {})
            }
        }

        compose.onNode(hasSetTextAction()).performTextReplacement("湖南")
        compose.waitUntil(8_000) { compose.onAllNodesWithText("14 个").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("长沙市 · 湖南 · CN").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("湖南省长沙")
        compose.waitUntil(8_000) { compose.onAllNodesWithText("1 个").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("添加并查看").performClick()
        assertEquals("openmeteo:1815577", added?.id)
    }

    @Test
    fun savedCityShowsOneStableNameAndWeatherPlaceholder() {
        compose.setContent {
            MaterialTheme {
                CityScreen(CityUiState(cities = listOf(city)), {}, {}, {}, {}, {})
            }
        }

        compose.onNodeWithText("城市管理").assertIsDisplayed()
        compose.onNodeWithText("添加常用城市，快速切换天气").assertIsDisplayed()
        compose.onNodeWithText("搜索城市").assertIsDisplayed()
        compose.onNodeWithText("我的城市").assertIsDisplayed()
        compose.onNodeWithText("长沙 · 湖南 · CN").assertIsDisplayed()
        compose.onNodeWithText("天气尚未加载").assertIsDisplayed()
    }

    @Test
    fun addActionMakesAutomaticCitySwitchClear() {
        var added: CityRef? = null
        compose.setContent {
            MaterialTheme {
                CityScreen(CityUiState(query = "长沙", candidates = listOf(city)), {}, { added = it }, {}, {}, {})
            }
        }

        compose.onNodeWithText("添加并查看").assertIsDisplayed().performClick()
        assertEquals(city, added)
    }
}
