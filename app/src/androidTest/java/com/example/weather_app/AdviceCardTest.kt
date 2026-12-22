package com.example.weather_app

import com.example.weather_app.ui.advice.TravelAdviceCard
import com.example.weather_app.ui.advice.TravelAdviceTip

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import com.example.weather_app.model.AdviceScene
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AdviceCardTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun sceneAndRetryAreVisibleAndClickableWithoutSourceDisclaimer() {
        var scene = AdviceScene.GENERAL
        var retries = 0
        compose.setContent {
            MaterialTheme {
                TravelAdviceCard(listOf(TravelAdviceTip("穿衣", "选择轻薄透气衣物。")),
                    false, AdviceScene.GENERAL,
                    { scene = it }, { retries++ })
            }
        }
        compose.onNodeWithText("智能生活建议").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText("DeepSeek").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("仅供参考").fetchSemanticsNodes().size)
        compose.onNodeWithText("选择轻薄透气衣物。").assertIsDisplayed()
        compose.onNodeWithText("通勤").performClick()
        assertEquals(AdviceScene.COMMUTE, scene)
        compose.onNodeWithText("户外").performClick()
        assertEquals(AdviceScene.OUTDOOR, scene)
        compose.onNodeWithText("重新获取").performClick()
        assertEquals(1, retries)
    }

    @Test
    fun loadingDoesNotClaimAdviceIsAiGenerated() {
        compose.setContent {
            MaterialTheme { TravelAdviceCard(null, true, AdviceScene.GENERAL, {}, {}) }
        }
        compose.onNodeWithText("正在结合当前天气生成建议…").assertIsDisplayed()
    }
}
