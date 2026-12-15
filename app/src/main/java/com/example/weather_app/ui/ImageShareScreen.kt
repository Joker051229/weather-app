package com.example.weather_app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.weather_app.core.*
import com.example.weather_app.data.repo.ImageServiceSettings
import com.example.weather_app.data.remote.SignedImageLoader
import com.example.weather_app.model.*
import kotlinx.coroutines.launch
import java.util.UUID

/** City-scoped photo sharing; selecting a file never uploads it without the explicit upload action. */
@Composable
fun ImageShareScreen(graph:AppGraph,city:CityRef?,onOpenCities:()->Unit,modifier:Modifier=Modifier) {
    val context=LocalContext.current
    val settings=remember{ImageServiceSettings(context)}
    val scope=rememberCoroutineScope()
    var photos by remember(city?.id){mutableStateOf(emptyList<ImageResource>())}
    var cursor by remember(city?.id){mutableStateOf<String?>(null)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf<String?>(null)}
    var configure by remember{mutableStateOf(false)}
    var revision by remember{mutableStateOf(0)}
    var pending by remember(city?.id){mutableStateOf<UploadImage?>(null)}
    var uploadKey by remember(city?.id){mutableStateOf(UUID.randomUUID().toString())}
    var detail by remember{mutableStateOf<ImageResource?>(null)}
    suspend fun load(next:String?=null) {
        if(city==null)return
        busy=true
        try { when(val result=graph.imageRepository.listImages(city.id,next)) {
            is AppResult.Success -> { photos=(if(next==null)result.value.items else photos+result.value.items).distinctBy{it.id};cursor=result.value.nextCursor;message=null }
            is AppResult.Failure -> message=result.detail?:result.error.defaultMessage
        } } finally {busy=false}
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if(uri!=null) {pending=UploadImage(uri.toString(),context.contentResolver.getType(uri)?:"image/*",0);uploadKey=UUID.randomUUID().toString();message="图片已选择，点击上传后才会共享"}
    }
    LaunchedEffect(city?.id,revision) { if(city!=null)load() }
    Column(modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text("实景分享",style=MaterialTheme.typography.headlineMedium)
        Text(city?.displayLabel?:"先添加城市，再分享当地天气照片")
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick={configure=true}){Text("连接设置")}
            OutlinedButton(onClick={scope.launch{load()}},enabled=city!=null && !busy){Text("刷新")}
            OutlinedButton(onClick=onOpenCities,enabled=!busy){Text("城市")}
        }
        if(city!=null) {
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick={picker.launch("image/*")},enabled=!busy){Text("选择照片")}
                Button(enabled=pending!=null && !busy,onClick={
                    val image=pending?:return@Button
                    scope.launch {
                        busy=true
                        try { when(val result=graph.imageRepository.uploadImage(city,image,uploadKey)) {
                            is AppResult.Success -> { pending=null;load();message="上传成功，同城用户现在可以查看" }
                            is AppResult.Failure -> message=(result.detail?:result.error.defaultMessage)+"；可重试或重新选择照片"
                        } } finally {busy=false}
                    }
                }){Text(if(busy)"处理中…" else if(pending==null)"上传到${city.name}" else "确认上传到${city.name}")}
            }
            Text("共享给持有服务访问权限的用户。支持JPEG、PNG和WebP；原图不超过10MiB。",style=MaterialTheme.typography.bodySmall)
        }
        message?.let {Text(it,color=MaterialTheme.colorScheme.primary)}
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(photos.isEmpty() && !busy)Text(if(city==null)"请先选择城市" else "暂无实景照片，或服务尚未连接")
        LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            items(photos,key={it.id}) { photo ->
                Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        SharedPhoto(photo.thumbnailUrl,settings.baseUrl,Modifier.fillMaxWidth().height(180.dp).clickable{
                            scope.launch {when(val result=graph.imageRepository.getImageDetail(photo.id)) {
                                is AppResult.Success -> detail=result.value
                                is AppResult.Failure -> message=result.error.defaultMessage
                            }}
                        })
                        Text(photo.caption?:"${city?.name.orEmpty()}天气实景")
                        Text(java.text.SimpleDateFormat("M月d日 HH:mm",java.util.Locale.CHINA).format(java.util.Date(photo.createdAt)),style=MaterialTheme.typography.bodySmall)
                        TextButton(onClick={scope.launch{load()}}){Text("刷新照片")}
                    }
                }
            }
            if(cursor!=null)item {OutlinedButton(enabled=!busy,onClick={scope.launch{load(cursor)}}){Text("加载更多")}}
        }
    }
    detail?.let { photo -> AlertDialog(onDismissRequest={detail=null},confirmButton={TextButton(onClick={detail=null}){Text("关闭")}},
        title={Text("${city?.name.orEmpty()} · 实景照片")},text={SharedPhoto(photo.imageUrl,settings.baseUrl,Modifier.fillMaxWidth().height(320.dp))}) }
    if(configure) {
        var url by remember{mutableStateOf(settings.baseUrl.ifBlank{"http://127.0.0.1:8080"})}
        var token by remember{mutableStateOf("")}
        var error by remember{mutableStateOf<String?>(null)}
        AlertDialog(onDismissRequest={configure=false},title={Text("实景服务连接")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("填写项目负责人提供的地址和访问令牌。留空令牌可保留原设置。")
            OutlinedTextField(url,{url=it},label={Text("服务地址")},singleLine=true)
            OutlinedTextField(token,{token=it},label={Text("访问令牌")},singleLine=true,visualTransformation=PasswordVisualTransformation())
            error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
        }},confirmButton={TextButton(onClick={
            try {settings.save(context,url,token.ifBlank{settings.token()});revision++;configure=false}
            catch(e:Exception){error="无法保存，请检查服务地址与访问令牌"}
        }){Text("保存")}},dismissButton={TextButton(onClick={configure=false}){Text("取消")}})
    }
}

@Composable
private fun SharedPhoto(url:String?,base:String,modifier:Modifier) {
    var bitmap by remember(url){mutableStateOf<android.graphics.Bitmap?>(null)}
    var finished by remember(url){mutableStateOf(false)}
    LaunchedEffect(url,base) {bitmap=url?.let{SignedImageLoader.load(it,base)};finished=true}
    Box(modifier) {
        val image=bitmap
        if(image!=null)Image(image.asImageBitmap(),"城市天气实景",Modifier.fillMaxSize(),contentScale=androidx.compose.ui.layout.ContentScale.Fit)
        else Text(if(finished)"图片加载失败，请刷新重试" else "图片加载中…")
    }
}
