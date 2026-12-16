package com.example.weather_app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.weather_app.model.CityRef
import com.example.weather_app.ui.CityUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CityScreenTest {
    @get:Rule val compose = createComposeRule()

    private val city = CityRef("openmeteo", "1", "长沙", "湖南", "CN", 28.2, 112.9, "Asia/Shanghai")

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
        compose.onNodeWithText("天气预警邮件").assertIsDisplayed()
        compose.onNodeWithText("接收邮箱").assertIsDisplayed()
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
