package com.example.weather_app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.weather_app.model.*
import com.example.weather_app.ui.advice.LifeAdviceGroup
import com.example.weather_app.ui.advice.TravelAdviceCard
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AdviceCardTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun allScenesAndAllCategoriesArePresentWithoutSwitchButtons() {
        var retries = 0
        val groups = listOf(AdviceScene.GENERAL, AdviceScene.COMMUTE, AdviceScene.OUTDOOR).map { scene ->
            LifeAdviceGroup(scene, AdviceBundle(
                "snapshot", 1000L, AdviceSource.AI,
                AdviceItem("${scene.name}穿衣内容"), AdviceItem("${scene.name}出行内容"),
                AdviceItem("${scene.name}户外内容"), AdviceItem("${scene.name}温差内容"),
            ))
        }
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TravelAdviceCard(groups, false) { retries++ }
                }
            }
        }
        compose.onNodeWithText("智能生活建议").assertIsDisplayed()
        groups.forEach { group ->
            compose.onNodeWithText(group.title).assertExists()
            with(group.advice) { listOf(clothing, travel, outdoor, temperatureChange) }.forEach { item ->
                compose.onNodeWithText(item.text).assertExists()
            }
        }
        listOf("日常", "通勤", "户外").forEach { label ->
            compose.onAllNodes(hasText(label) and hasClickAction()).assertCountEquals(0)
        }
        compose.onAllNodesWithText("DeepSeek").assertCountEquals(0)
        compose.onAllNodesWithText("仅供参考").assertCountEquals(0)
        compose.onNodeWithText("重新获取").performScrollTo().performClick()
        assertEquals(1, retries)
    }

    @Test
    fun loadingDoesNotClaimAdviceIsAiGenerated() {
        compose.setContent {
            MaterialTheme { TravelAdviceCard(null, true, {}) }
        }
        compose.onNodeWithText("正在结合当前天气生成建议…").assertIsDisplayed()
    }
}
