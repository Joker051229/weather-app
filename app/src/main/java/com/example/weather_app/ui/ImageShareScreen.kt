package com.example.weather_app.ui

import android.graphics.ImageDecoder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.weather_app.core.*
import com.example.weather_app.data.repo.ImageServiceSettings
import com.example.weather_app.data.remote.SignedImageLoader
import com.example.weather_app.model.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val ShareInk = Color(0xFF172B4D)
private val ShareMuted = Color(0xFF8796AA)
private val ShareBlue = Color(0xFF527DEB)
private val SharePale = Color(0xFFEAF1FF)
private val ShareBorder = Color(0xFFE1E9F5)

/**
 * 实景分享页面：按当前城市加载图片，支持选图预览、确认上传、分页查看与图片详情。
 * 上传/查询通过 ImageRepository；选图仅准备本地预览，用户点击上传后才发送文件。
 */
@Composable
fun ImageShareScreen(graph: AppGraph, city: CityRef?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settings = remember { ImageServiceSettings(context) }
    val scope = rememberCoroutineScope()
    var photos by remember(city?.id) { mutableStateOf(emptyList<ImageResource>()) }
    var cursor by remember(city?.id) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var loadError by remember(city?.id) { mutableStateOf<String?>(null) }
    var configure by remember { mutableStateOf(false) }
    var revision by remember { mutableStateOf(0) }
    var pending by remember(city?.id) { mutableStateOf<UploadImage?>(null) }
    var uploadKey by remember(city?.id) { mutableStateOf(UUID.randomUUID().toString()) }
    var preview by remember(uploadKey, pending?.uri) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var previewLoading by remember(uploadKey, pending?.uri) { mutableStateOf(pending != null) }
    var detail by remember { mutableStateOf<ImageResource?>(null) }

    // 选图后在 IO 线程解码缩略预览，限制尺寸以减少内存占用。
    LaunchedEffect(uploadKey, pending?.uri) {
        val uri = pending?.uri ?: return@LaunchedEffect
        preview = withContext(Dispatchers.IO) {
            try {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, Uri.parse(uri))) { decoder, info, _ ->
                    val size = info.size
                    val scale = minOf(1f, 1024f / maxOf(size.width, size.height))
                    decoder.setTargetSize(
                        (size.width * scale).toInt().coerceAtLeast(1),
                        (size.height * scale).toInt().coerceAtLeast(1),
                    )
                }
            } catch (_: java.io.IOException) {
                null
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        previewLoading = false
    }

    // 无游标时刷新首屏；有游标时追加下一页，并按图片 id 去重。
    suspend fun load(next: String? = null) {
        if (city == null) return
        busy = true
        try {
            when (val result = graph.imageRepository.listImages(city.id, next)) {
                is AppResult.Success -> {
                    photos = (if (next == null) result.value.items else photos + result.value.items).distinctBy { it.id }
                    cursor = result.value.nextCursor
                    loadError = null
                }
                is AppResult.Failure -> loadError = result.detail ?: result.error.defaultMessage
            }
        } finally {
            busy = false
        }
    }

    // 系统相册返回内容 URI，保存为 UploadImage；真正上传由下方确认按钮触发。
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            pending = UploadImage(uri.toString(), context.contentResolver.getType(uri) ?: "image/*", 0)
            uploadKey = UUID.randomUUID().toString()
            message = null
        }
    }
    LaunchedEffect(city?.id, revision) { if (city != null) load() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("实景分享", color = ShareInk, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Text(city?.displayLabel ?: "先在首页添加城市", color = ShareMuted, fontSize = 13.sp)
                }
                if (!settings.managed) TextButton(onClick = { configure = true }) { Text("服务设置") }
            }
        }

        if (city == null) {
            item {
                ShareEmptyCard(
                    title = "还没有可分享的城市",
                    description = "返回天气首页，使用右上角入口添加或管理城市。",
                )
            }
        } else {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(20.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ShareBorder),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PhotoGlyph(Modifier.size(48.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("分享此刻天气实景", color = ShareInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Text("选好照片后确认上传，同城用户即可查看", color = ShareMuted, fontSize = 12.sp)
                            }
                        }
                        if (pending != null) {
                            val selected = preview
                            when {
                                selected != null -> Image(
                                    bitmap = selected.asImageBitmap(),
                                    contentDescription = "待上传照片预览",
                                    modifier = Modifier.fillMaxWidth().height(220.dp)
                                        .clip(RoundedCornerShape(14.dp)).background(SharePale),
                                    contentScale = ContentScale.Fit,
                                )
                                previewLoading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                                else -> Text("无法预览这张照片，请重新选择", color = MaterialTheme.colorScheme.error)
                            }
                            TextButton(onClick = { pending = null; message = null }, enabled = !busy) {
                                Text("取消选择")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { picker.launch("image/*") },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                            ) { Text(if (pending == null) "选择照片" else "更换照片") }
                            Button(
                                enabled = pending != null && preview != null && !busy,
                                onClick = {
                                    val image = pending ?: return@Button
                                    scope.launch {
                                        busy = true
                                        try {
                                            when (val result = graph.imageRepository.uploadImage(city, image, uploadKey)) {
                                                is AppResult.Success -> {
                                                    pending = null
                                                    load()
                                                    message = "上传成功，同城用户现在可以查看"
                                                }
                                                is AppResult.Failure -> message =
                                                    (result.detail ?: result.error.defaultMessage) + "；可重试或重新选择照片"
                                            }
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                            ) { Text(if (busy) "处理中…" else "确认上传") }
                        }
                        Text("支持 JPEG、PNG、WebP，原图不超过 10 MiB", color = ShareMuted, fontSize = 11.sp)
                        if (message != null) {
                            Text(message!!, color = ShareBlue, fontSize = 12.sp)
                        }
                    }
                }
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("城市实景", color = ShareInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { scope.launch { load() } }, enabled = !busy) { Text("刷新") }
                }
            }
            if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }

            if (loadError != null && photos.isNotEmpty() && !busy) {
                item { Text(loadError!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
            }
            if (loadError != null && photos.isEmpty() && !busy) {
                item {
                    ShareEmptyCard(
                        title = "照片暂时无法加载",
                        description = loadError!!,
                    )
                }
            } else if (photos.isEmpty() && !busy) {
                item {
                    ShareEmptyCard(
                        title = "这里还没有实景照片",
                        description = "选择一张当地天气照片上传，和大家分享此刻的城市。",
                    )
                }
            }

            items(photos, key = { it.id }) { photo ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(20.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ShareBorder),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SharedPhoto(
                            photo.thumbnailUrl,
                            settings.baseUrl,
                            Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(16.dp)).clickable {
                                scope.launch {
                                    when (val result = graph.imageRepository.getImageDetail(photo.id)) {
                                        is AppResult.Success -> detail = result.value
                                        is AppResult.Failure -> message = result.error.defaultMessage
                                    }
                                }
                            },
                        )
                        Text(photo.caption ?: "${city.name}天气实景", color = ShareInk, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "${city.name}  ·  ${SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(photo.createdAt))}",
                            color = ShareMuted,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
            if (cursor != null) {
                item {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = { scope.launch { load(cursor) } },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    ) { Text("加载更多照片") }
                }
            }
        }
    }

    detail?.let { photo ->
        AlertDialog(
            onDismissRequest = { detail = null },
            confirmButton = { TextButton(onClick = { detail = null }) { Text("关闭") } },
            title = { Text("${city?.name.orEmpty()} · 实景照片") },
            text = { SharedPhoto(photo.imageUrl, settings.baseUrl, Modifier.fillMaxWidth().height(320.dp), fit = true) },
        )
    }
    if (configure) {
        var url by remember { mutableStateOf(settings.baseUrl.ifBlank { "http://127.0.0.1:8080" }) }
        var token by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { configure = false },
            title = { Text("实景服务连接") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (settings.baseUrl.isBlank()) "填写负责人提供的服务器地址和访问码。"
                        else "首次连接时输入负责人提供的访问码。")
                    OutlinedTextField(url, { url = it }, label = { Text("服务地址") }, singleLine = true)
                    OutlinedTextField(value = token, onValueChange = { token = it }, label = { Text("访问码") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        settings.save(context, url, token.ifBlank { settings.token() })
                        revision++
                        configure = false
                    } catch (e: Exception) {
                        error = "无法保存，请检查服务地址与访问码"
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { configure = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun ShareEmptyCard(title: String, description: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(20.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, ShareBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PhotoGlyph(Modifier.size(54.dp))
            Text(title, color = ShareInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(description, color = ShareMuted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun PhotoGlyph(modifier: Modifier = Modifier) {
    Canvas(modifier.background(SharePale, RoundedCornerShape(16.dp)).padding(12.dp)) {
        val stroke = 2.dp.toPx()
        drawRoundRect(
            color = ShareBlue,
            topLeft = Offset(size.width * .08f, size.height * .12f),
            size = androidx.compose.ui.geometry.Size(size.width * .84f, size.height * .76f),
            cornerRadius = CornerRadius(4.dp.toPx()),
            style = Stroke(stroke),
        )
        drawCircle(ShareBlue, radius = size.minDimension * .08f, center = Offset(size.width * .69f, size.height * .34f))
        val hill = Path().apply {
            moveTo(size.width * .16f, size.height * .78f)
            lineTo(size.width * .42f, size.height * .49f)
            lineTo(size.width * .57f, size.height * .65f)
            lineTo(size.width * .72f, size.height * .52f)
            lineTo(size.width * .86f, size.height * .78f)
            close()
        }
        drawPath(hill, ShareBlue.copy(alpha = .72f))
    }
}

@Composable
private fun SharedPhoto(url: String?, base: String, modifier: Modifier, fit: Boolean = false) {
    var bitmap by remember(url) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var finished by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url, base) {
        bitmap = runCatching { url?.let { SignedImageLoader.load(it, base) } }.getOrNull()
        finished = true
    }
    Box(modifier.background(SharePale), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) {
            Image(
                image.asImageBitmap(),
                contentDescription = "城市天气实景照片，点击查看大图",
                modifier = Modifier.fillMaxSize(),
                contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
            )
        } else if (finished) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PhotoGlyph(Modifier.size(48.dp))
                Text("图片暂时无法加载", color = ShareMuted, fontSize = 12.sp)
            }
        } else {
            CircularProgressIndicator(color = ShareBlue, modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
        }
    }
}
