package com.example.weather_app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.example.weather_app.core.*
import com.example.weather_app.model.*
import kotlinx.coroutines.launch

private val LocalInk = Color(0xFF172B4D)
private val LocalMuted = Color(0xFF8796AA)
private val LocalBlue = Color(0xFF527DEB)
private val LocalPale = Color(0xFFEAF1FF)
private val LocalBorder = Color(0xFFE1E9F5)

/**
 * 本地数据页面：展示查询历史、重新查询入口，以及缓存/历史清理操作。
 * 所有读写通过 LocalStore，Compose 不直接执行 SQL；实际实现为 SQLiteLocalStore。
 */
@Composable
fun LocalDataScreen(graph: AppGraph, onRecall: (CityRef) -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var history by remember { mutableStateOf(emptyList<QueryHistory>()) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<ClearScope?>(null) }

    // 读取数据库中的查询记录，赋值给 Compose 状态后，列表自动更新。
    suspend fun refresh() {
        when (val result = graph.localStore.readHistory()) {
            is AppResult.Success -> history = result.value
            is AppResult.Failure -> message = result.error.defaultMessage
        }
    }

    LaunchedEffect(Unit) { refresh() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("本地数据", color = LocalInk, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("天气缓存与查询记录", color = LocalMuted, fontSize = 13.sp)
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(20.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, LocalBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    LocalStorageGlyph(Modifier.size(48.dp))
                    Text(
                        "已加载的天气可在离线时查看，并保留原更新时间。缓存超过 24 小时后，不再作为当前天气显示。",
                        color = LocalMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { confirm = ClearScope.CACHE },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("清理天气缓存", fontSize = 12.sp) }
                OutlinedButton(
                    onClick = { confirm = ClearScope.HISTORY },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("清理查询历史", fontSize = 12.sp) }
            }
        }

        message?.let { status ->
            item { Text(status, color = LocalBlue, fontSize = 12.sp) }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("最近查询", color = LocalInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("${history.size} 条", color = LocalMuted, fontSize = 12.sp)
            }
        }

        if (history.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(20.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, LocalBorder),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LocalStorageGlyph(Modifier.size(54.dp))
                        Text("还没有查询记录", color = LocalInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("成功加载天气后，记录会显示在这里。", color = LocalMuted, fontSize = 12.sp)
                    }
                }
            }
        }

        items(history, key = { it.id }) { item ->
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(20.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, LocalBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, top = 14.dp, end = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(item.city.displayLabel, color = LocalInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("${item.temperatureC?.let { "${it}°C" } ?: "温度暂无"} · ${item.source}", color = LocalMuted, fontSize = 12.sp)
                        Text(
                            java.text.SimpleDateFormat("M月d日 HH:mm", java.util.Locale.CHINA).format(java.util.Date(item.queriedAt)),
                            color = LocalMuted,
                            fontSize = 11.sp,
                        )
                    }
                    TextButton(onClick = { onRecall(item.city) }) { Text("重新查询", color = LocalBlue, fontSize = 12.sp) }
                }
            }
        }
    }

    // 先确认要清理的范围，再调用数据库；缓存与历史分开清理，保留已关注城市。
    confirm?.let { selected ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("确认清理？") },
            text = { Text("本操作只清理${if (selected == ClearScope.CACHE) "天气缓存" else "查询历史"}，保留城市列表与当前选择。") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val result = graph.localStore.clear(selected)
                        message = if (result is AppResult.Success) "清理完成" else "清理失败，请重试"
                        confirm = null
                        refresh()
                    }
                }) { Text("清理") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun LocalStorageGlyph(modifier: Modifier = Modifier) {
    Canvas(modifier.background(LocalPale, RoundedCornerShape(16.dp)).padding(11.dp)) {
        val stroke = 2.dp.toPx()
        val left = size.width * .14f
        val right = size.width * .86f
        val top = size.height * .18f
        val bottom = size.height * .82f
        drawOval(LocalBlue, topLeft = Offset(left, top), size = androidx.compose.ui.geometry.Size(right - left, size.height * .22f), style = Stroke(stroke))
        drawLine(LocalBlue, Offset(left, top + size.height * .1f), Offset(left, bottom - size.height * .1f), strokeWidth = stroke)
        drawLine(LocalBlue, Offset(right, top + size.height * .1f), Offset(right, bottom - size.height * .1f), strokeWidth = stroke)
        drawArc(LocalBlue, 0f, 180f, false, Offset(left, bottom - size.height * .22f), androidx.compose.ui.geometry.Size(right - left, size.height * .22f), style = Stroke(stroke))
        drawArc(LocalBlue, 0f, -180f, false, Offset(left, top + size.height * .2f), androidx.compose.ui.geometry.Size(right - left, size.height * .22f), style = Stroke(stroke))
    }
}
