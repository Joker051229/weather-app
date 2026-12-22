package com.example.weather_app.ui.city

import androidx.compose.foundation.border
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.weather_app.data.repo.CityRepository
import com.example.weather_app.model.CityRef
import com.example.weather_app.ui.CityUiState
import com.example.weather_app.ui.common.Ink
import com.example.weather_app.ui.common.Muted
import com.example.weather_app.ui.common.Sky
import com.example.weather_app.R

/**
 * 城市管理：搜索城市、添加关注、切换当前城市和删除城市。
 * 页面读取 CityUiState；查询与数据库操作由 WeatherAppState 转交 CityRepository。
 * 底部的插画与分区标题仅服务于本页面，因此作为私有组件保留在此文件。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CityScreen(
    cityUi: CityUiState,
    onQueryChange: (String) -> Unit,
    onAdd: (CityRef) -> Unit,
    onSelect: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 城市列表、搜索候选项和消息统一来自 CityUiState，页面通过回调发起增删切换操作。
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("城市管理", color = Ink, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                    Text("添加常用城市，快速切换天气", color = Muted, fontSize = 12.sp)
                }
                CityManagementIllustration(Modifier.size(width = 78.dp, height = 56.dp))
            }
            OutlinedTextField(
                value = cityUi.query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                label = { Text("搜索城市") },
                placeholder = { Text("输入城市或省份，例如 长沙、湖南") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null, tint = Muted) },
                trailingIcon = if (cityUi.query.isNotBlank()) ({
                    TextButton(onClick = { onQueryChange("") }) { Text("清除", color = Muted) }
                }) else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
            cityUi.message?.let { message ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(message, color = Sky, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClearMessage) { Text("知道了", color = Muted, fontSize = 12.sp) }
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        if (cityUi.query.isNotBlank()) {
            item {
                CitySectionTitle(
                    title = if (cityUi.searchError != null) "搜索失败" else "搜索结果",
                    trailing = if (cityUi.searching) "搜索中…" else cityUi.candidates.size.takeIf { it > 0 }?.let { "$it 个" },
                    error = cityUi.searchError != null,
                )
                cityUi.searchError?.let { Text(it, color = Color(0xFFC1502E), fontSize = 12.sp) }
                if (!cityUi.searching && cityUi.searchError == null && cityUi.candidates.isEmpty()) {
                    Text("没有匹配城市，换个关键词试试", color = Muted, fontSize = 13.sp)
                }
            }
            items(cityUi.candidates, key = { it.id }) { candidate ->
                val saved = candidate.id in cityUi.savedIds
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(Color.White).border(1.dp, Color(0xFFE9EEF6), RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(candidate.displayLabel, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    }
                    TextButton(onClick = { if (!saved) onAdd(candidate) }, enabled = !saved) {
                        Text(if (saved) "已添加" else "添加并查看", color = if (saved) Muted else Sky)
                    }
                }
            }
            item { Spacer(Modifier.height(18.dp)) }
        }

        item {
            CitySectionTitle("我的城市", "${cityUi.cities.size}/${CityRepository.MAX_CITIES}")
        }

        items(cityUi.cities, key = { it.id }) { city ->
            val isCurrent = city.id == cityUi.currentId
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(if (isCurrent) Color(0xFFF7FAFF) else Color.White)
                    .border(1.dp, if (isCurrent) Color(0xFFD9E5FF) else Color(0xFFE9EEF6), RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clickable { onSelect(city.id) }, verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(if (isCurrent) Color(0xFFEAF0FF) else Color(0xFFF1F4F8)), contentAlignment = Alignment.Center) {
                            Icon(painterResource(R.drawable.ic_cities), contentDescription = null, tint = if (isCurrent) Sky else Muted)
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(city.displayLabel, color = Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                if (isCurrent) {
                                    Text("当前", color = Sky, fontSize = 11.sp,
                                        modifier = Modifier.background(Color(0xFFEAF0FF), RoundedCornerShape(50))
                                            .padding(horizontal = 8.dp, vertical = 4.dp))
                                }
                            }
                            Text(cityUi.summaries[city.id] ?: "天气尚未加载", color = Muted, fontSize = 12.sp)
                        }
                    }
                TextButton(onClick = { onRemove(city.id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("删除", color = Muted) }
                }
            }
        }

        if (cityUi.cities.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(20.dp)) {
                    Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        CityManagementIllustration(Modifier.size(width = 76.dp, height = 54.dp))
                        Text("还没有城市，搜索后添加即可查看天气", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(start = 14.dp))
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun CitySectionTitle(title: String, trailing: String? = null, error: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = if (error) Color(0xFFC1502E) else Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        trailing?.let { Text(it, color = Muted, fontSize = 12.sp) }
    }
}

@Composable
private fun CityManagementIllustration(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawCircle(Color(0xFFFFD987), radius = h * .15f, center = androidx.compose.ui.geometry.Offset(w * .73f, h * .25f))
        drawCircle(Color(0xFFBBD8F7), radius = h * .21f, center = androidx.compose.ui.geometry.Offset(w * .40f, h * .38f))
        drawCircle(Color(0xFFBBD8F7), radius = h * .25f, center = androidx.compose.ui.geometry.Offset(w * .57f, h * .33f))
        drawCircle(Color(0xFFBBD8F7), radius = h * .18f, center = androidx.compose.ui.geometry.Offset(w * .73f, h * .40f))
        val baseline = h * .92f
        val buildings = listOf(
            Triple(.08f, .38f, Color(0xFF9CBCE8)),
            Triple(.29f, .54f, Color(0xFF83A8DB)),
            Triple(.55f, .43f, Color(0xFFA9C4E8)),
            Triple(.77f, .31f, Color(0xFF91B3E0)),
        )
        buildings.forEachIndexed { index, (x, height, color) ->
            val left = w * x
            val buildingWidth = w * if (index == 1) .20f else .17f
            val top = baseline - h * height
            drawRoundRect(color, androidx.compose.ui.geometry.Offset(left, top),
                androidx.compose.ui.geometry.Size(buildingWidth, baseline - top),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
            repeat(2) { row ->
                drawCircle(Color.White.copy(alpha = .78f), radius = 1.2.dp.toPx(),
                    center = androidx.compose.ui.geometry.Offset(left + buildingWidth * .35f, top + h * (.12f + row * .13f)))
                drawCircle(Color.White.copy(alpha = .78f), radius = 1.2.dp.toPx(),
                    center = androidx.compose.ui.geometry.Offset(left + buildingWidth * .68f, top + h * (.12f + row * .13f)))
            }
        }
    }
}
