package com.example.weather_app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.weather_app.core.*
import com.example.weather_app.model.*
import kotlinx.coroutines.launch

/** Local database controls go through LocalStore, never SQL in Compose. */
@Composable
fun LocalDataScreen(graph:AppGraph,onRecall:(CityRef)->Unit,modifier:Modifier=Modifier) {
    val scope=rememberCoroutineScope()
    var history by remember{mutableStateOf(emptyList<QueryHistory>())}
    var message by remember{mutableStateOf<String?>(null)}
    var confirm by remember{mutableStateOf<ClearScope?>(null)}
    suspend fun refresh() { when(val result=graph.localStore.readHistory()) {
        is AppResult.Success -> history=result.value
        is AppResult.Failure -> message=result.error.defaultMessage
    } }
    LaunchedEffect(Unit){refresh()}
    Column(modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("本地数据",style=MaterialTheme.typography.headlineMedium)
        Text("已加载的天气可在离线时查看，并保留原更新时间。缓存超过24小时后不再作为当前天气显示。")
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick={confirm=ClearScope.CACHE}){Text("清理天气缓存")}
            OutlinedButton(onClick={confirm=ClearScope.HISTORY}){Text("清理查询历史")}
        }
        message?.let{Text(it)}
        Text("最近查询",style=MaterialTheme.typography.titleLarge)
        if(history.isEmpty())Text("暂无成功的天气查询记录")
        LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            items(history,key={it.id}) { item -> Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(12.dp)) {
                    Text(item.city.displayLabel)
                    Text("${item.temperatureC?.let{"$it°C"}?:"温度暂无"} · ${item.source}")
                    Text(java.text.SimpleDateFormat("M月d日 HH:mm",java.util.Locale.CHINA).format(java.util.Date(item.queriedAt)))
                    TextButton(onClick={onRecall(item.city)}){Text("重新查询")}
                }
            } }
        }
    }
    confirm?.let { selected -> AlertDialog(onDismissRequest={confirm=null},title={Text("确认清理？")},
        text={Text("本操作只清理${if(selected==ClearScope.CACHE)"天气缓存" else "查询历史"}，保留城市列表与当前选择。")},
        confirmButton={TextButton(onClick={scope.launch{
            val result=graph.localStore.clear(selected)
            message=if(result is AppResult.Success)"清理完成" else "清理失败，请重试"
            confirm=null;refresh()
        }}){Text("清理")}},dismissButton={TextButton(onClick={confirm=null}){Text("取消")}}) }
}
