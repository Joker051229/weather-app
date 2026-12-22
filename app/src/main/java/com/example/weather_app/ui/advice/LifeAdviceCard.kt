package com.example.weather_app.ui.advice

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.weather_app.ui.common.Ink

/**
 * 智能生活建议卡片：首页同时展示日常、通勤、户外三组建议，不需要切换按钮。
 * 该组件只负责显示，天气组装和接口调用在 LifeAdviceState 与 BackendAdviceRepository 中。
 */
/** 单条建议的展示模型，category 是分类标签，message 是建议正文。 */
data class TravelAdviceTip(val category: String, val message: String)

@Composable
internal fun TravelAdviceCard(
    advice: List<LifeAdviceGroup>?, loading: Boolean,
    onRetry: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE9F3F0)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("智能生活建议", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("生活小贴士", color = Color(0xFF537F72), fontSize = 11.sp,
                    modifier = Modifier.background(Color.White.copy(alpha = .7f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp))
            }
            // 三组加载完成后全部展开；各组四类文本均来自该场景的独立请求结果。
            if (loading) {
                androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Color(0xFF537F72))
                Text("正在结合当前天气生成建议…", color = Ink, fontSize = 14.sp)
            } else if (advice == null) {
                Text("暂未获取建议，请稍后重试。", color = Ink, fontSize = 14.sp)
            } else {
                advice.forEach { group ->
                    Text(group.title, color = Color(0xFF537F72), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    val tips = with(group.advice) { listOf(
                        TravelAdviceTip("穿衣", clothing.text), TravelAdviceTip("出行", travel.text),
                        TravelAdviceTip("户外", outdoor.text), TravelAdviceTip("温差", temperatureChange.text),
                    ) }
                    tips.forEach { tip ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = .62f))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(tip.category, color = Color(0xFF537F72), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.width(42.dp).padding(top = 2.dp))
                            Text(tip.message, color = Ink, fontSize = 13.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            if (!loading) {
                TextButton(onClick = onRetry) { Text("重新获取", color = Color(0xFF537F72)) }
            }
        }
    }
}
