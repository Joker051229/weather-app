package com.example.weather_app.feature

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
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
import com.example.weather_app.BuildConfig
import com.example.weather_app.core.*
import com.example.weather_app.model.*
import com.example.weather_app.ui.AppGraph
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.security.KeyStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 实景图片分享：本功能的页面、处理和数据实现集中在本文件。
 * 讲解顺序：ImageShareScreen() → ConfiguredImageRepository → HttpImageRepository → SharedPhoto()。
 * 公共数据结构在 model/，页面切换在 ui/WeatherApp.kt；服务端仍独立运行。
 */

// ========================================================================
// 1. 实景页面、选图预览、上传与详情入口
// ========================================================================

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

// ========================================================================
// 2. 图片服务配置、会话与客户端装配
// ========================================================================

/** Private endpoint configuration; the service token is encrypted using the Android Keystore. */
class ImageServiceSettings(context:Context) {
    private val prefs=context.applicationContext.getSharedPreferences("image_service",Context.MODE_PRIVATE)
    val managed: Boolean get() = BuildConfig.IMAGE_SERVICE_URL.isNotEmpty()
    val baseUrl: String get() = BuildConfig.IMAGE_SERVICE_URL.ifEmpty { prefs.getString("base_url", "").orEmpty() }
    private val urlKey get() = if (managed) "cloud_base_url" else "base_url"
    private val tokenKey get() = if (managed) "cloud_token" else "token"
    private fun key():SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        return (store.getKey("weather-image-service",null) as? SecretKey) ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("weather-image-service",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    fun token():String { return try {
        if (prefs.getString(urlKey, null) != baseUrl) return ""
        val bytes=Base64.decode(prefs.getString(tokenKey,null)?:return "",Base64.NO_WRAP)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes.copyOfRange(0,12)))
        String(cipher.doFinal(bytes.copyOfRange(12,bytes.size)),Charsets.UTF_8)
    } catch(e:Exception) { "" } }
    fun save(context:Context,url:String,token:String) {
        HttpImageRepository(context,url.trim(),token.trim()) // Validate before replacing saved settings.
        val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key())
        val encrypted=Base64.encodeToString(cipher.iv+cipher.doFinal(token.trim().toByteArray()),Base64.NO_WRAP)
        check(prefs.edit().putString(urlKey,url.trim().trimEnd('/')).putString(tokenKey,encrypted).commit())
    }

    /** One-shot handoff written via adb run-as into private cache by the local preview script. */
    internal fun importLocalPreview(context: Context) {
        if (!BuildConfig.DEBUG || managed) return
        val file = File(context.cacheDir, "image-preview.json")
        if (!file.isFile) return
        val imported = try {
            if (file.length() !in 1..4096) return
            val config = JSONObject(file.readText())
            val url = URI(config.getString("baseUrl"))
            if (url.scheme != "http" || url.host != "127.0.0.1" || url.port !in 1..65535 ||
                url.rawUserInfo != null || url.rawPath.isNotEmpty() || url.rawQuery != null || url.rawFragment != null ||
                config.getLong("expiresAt") <= System.currentTimeMillis()) return
            save(context, url.toString(), config.getString("token"))
            true
        } catch (_: Exception) {
            // A bad local handoff must not prevent weather from opening.
            false
        } finally {
            file.delete()
        }
        if (imported && !file.exists()) {
            runCatching { File(context.cacheDir, "image-preview-ready").createNewFile() }
        }
    }
}

class ConfiguredImageRepository(private val context:Context):ImageRepository {
    private val settings = ImageServiceSettings(context)
    private val sessionLock = Mutex()

    private suspend fun client(rejectedToken: String? = null): AppResult<HttpImageRepository> = sessionLock.withLock {
        withContext(Dispatchers.IO) {
            val base = settings.baseUrl
            val token = settings.token().ifBlank { null }
            if (base.isBlank() || (!settings.managed && token == null)) {
                return@withContext AppResult.Failure(AppError.Unavailable, "请先配置实景服务连接")
            }
            val http = HttpImageRepository(context, base, token)
            if (!settings.managed || (token != null && token != rejectedToken)) return@withContext AppResult.Success(http)
            when (val guest = http.openGuestSession()) {
                is AppResult.Failure -> guest
                is AppResult.Success -> try {
                    settings.save(context, base, guest.value)
                    AppResult.Success(HttpImageRepository(context, base, guest.value))
                } catch (_: Exception) {
                    AppResult.Failure(AppError.Storage, "无法保存实景会话，请重试")
                }
            }
        }
    }

    private suspend fun <T> invoke(block:suspend (HttpImageRepository)->AppResult<T>):AppResult<T> {
        val first = when (val result = client()) {
            is AppResult.Success -> result.value
            is AppResult.Failure -> return result
        }
        val result = block(first)
        if (!settings.managed || (result as? AppResult.Failure)?.error != AppError.Auth) return result
        return when (val renewed = client(rejectedToken = first.token)) {
            is AppResult.Success -> block(renewed.value)
            is AppResult.Failure -> renewed
        }
    }
    override suspend fun uploadImage(city:CityRef,image:UploadImage,idempotencyKey:String)=invoke{it.uploadImage(city,image,idempotencyKey)}
    override suspend fun listImages(cityId:String,cursor:String?,limit:Int)=invoke{it.listImages(cityId,cursor,limit)}
    override suspend fun getImageDetail(imageId:String)=invoke{it.getImageDetail(imageId)}
}

// ========================================================================
// 3. 图片上传、列表与详情的 HTTP 请求
// ========================================================================

/** Client for API-017—019; content URIs stay on the device, only sanitized bytes are uploaded. */
/**
 * 实景分享网络实现：把手机选取的图片以 multipart 上传，并解析同城列表/详情。
 * 服务地址和令牌由外部配置；页面通过 ImageRepository 接口调用这里。
 */
class HttpImageRepository(context:Context,baseUrl:String,internal val token:String?):ImageRepository {
    private val context=context.applicationContext
    private val base=baseUrl.trimEnd('/')
    init {
        val uri=java.net.URI(base)
        require(uri.userInfo==null && uri.query==null && uri.fragment==null && !uri.host.isNullOrBlank())
        require(uri.scheme=="https" || (uri.scheme=="http" && uri.host in setOf("127.0.0.1","localhost","10.0.2.2")))
        require(token == null || (token.isNotBlank() && !token.contains('\r') && !token.contains('\n')))
    }
    // 读取并校验选图，组装城市信息和图片内容；幂等键用于识别同一次上传重试。
    override suspend fun uploadImage(city:CityRef,image:UploadImage,idempotencyKey:String):AppResult<ImageResource> = withContext(Dispatchers.IO) {
        if(!city.isValid() || idempotencyKey.isBlank())return@withContext AppResult.Failure(AppError.InvalidInput)
        try {
            val source=context.contentResolver.openInputStream(Uri.parse(image.uri))?.use{it.readUpTo(10*1024*1024+1)}
                ?:return@withContext AppResult.Failure(AppError.InvalidInput,"无法读取图片，请重新选择")
            if(source.size>10*1024*1024)return@withContext AppResult.Failure(AppError.Unavailable,"原图不能超过10MiB")
            // ImageDecoder applies camera orientation before JPEG encoding, as in the preview.
            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(source))) { decoder, info, _ ->
                val (width, height) = info.size.let { it.width to it.height }
                if (width <= 0 || height <= 0 || width.toLong() * height > 16_000_000) {
                    throw InvalidPhoto("图片无效或像素超过1600万")
                }
                val scale = minOf(1.0, 2048.0 / maxOf(width, height))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
            }
            val bytes = try {
                ByteArrayOutputStream().also {
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it)) throw InvalidPhoto("图片编码失败")
                }.toByteArray()
            } finally {
                bitmap.recycle()
            }
            if(bytes.size>5*1024*1024)return@withContext AppResult.Failure(AppError.Unavailable,"处理后的图片超过5MiB")
            val boundary="weather-${UUID.randomUUID()}"
            val cityJson=JSONObject().put("id",city.id).put("provider",city.provider).put("providerCityId",city.providerCityId)
                .put("name",city.name).put("adminArea",city.adminArea).put("countryCode",city.countryCode)
                .put("latitude",city.latitude).put("longitude",city.longitude).put("timezone",city.timezone)
            val body=ByteArrayOutputStream().apply {
                write("--$boundary\r\nContent-Disposition: form-data; name=\"cityRef\"\r\n\r\n$cityJson\r\n".toByteArray())
                write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"weather.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n".toByteArray())
                write(bytes);write("\r\n--$boundary--\r\n".toByteArray())
            }.toByteArray()
            request("/api/v1/images","POST",body,"multipart/form-data; boundary=$boundary",idempotencyKey).decode(::resource)
        } catch(e:InvalidPhoto) { AppResult.Failure(AppError.InvalidPayload,e.message) }
          catch(e:ImageDecoder.DecodeException) { AppResult.Failure(AppError.InvalidPayload,"图片解码失败") }
          catch(e:SecurityException) { AppResult.Failure(AppError.InvalidInput,"图片访问权限已失效，请重新选择") }
          catch(e:IOException) { AppResult.Failure(AppError.Network,"读取或上传图片失败") }
    }
    // 同城图片查询：cursor 为空读取第一页，下一页使用服务器返回的 nextCursor。
    override suspend fun listImages(cityId:String,cursor:String?,limit:Int):AppResult<ImagePage> {
        val query="?limit=$limit"+(cursor?.let{"&cursor=${encode(it)}"}?:"")
        return request("/api/v1/cities/${encode(cityId)}/images$query").decode { j ->
            val a=j.getJSONArray("items");ImagePage((0 until a.length()).map{resource(a.getJSONObject(it))},j.nullableText("nextCursor"))
        }
    }
    override suspend fun getImageDetail(imageId:String):AppResult<ImageResource> = request("/api/v1/images/${encode(imageId)}").decode(::resource)
    internal suspend fun openGuestSession(): AppResult<String> =
        request("/api/v1/guest-sessions", method = "POST").decode { payload -> payload.getString("token") }
    private fun <T> AppResult<JSONObject>.decode(parse:(JSONObject)->T):AppResult<T> = when(this) {
        is AppResult.Failure -> this
        is AppResult.Success -> try {AppResult.Success(parse(value))}
            catch(e:org.json.JSONException){AppResult.Failure(AppError.InvalidPayload)}
    }
    private suspend fun request(path:String,method:String="GET",body:ByteArray?=null,type:String?=null,key:String?=null):AppResult<JSONObject> = withContext(Dispatchers.IO) {
        var connection:HttpURLConnection?=null
        try {
            connection=(URL(base+path).openConnection() as HttpURLConnection).apply {
                requestMethod=method;connectTimeout=10_000;readTimeout=if(body==null)15_000 else 60_000
                instanceFollowRedirects=false
                token?.let { setRequestProperty("Authorization","Bearer $it") }
                setRequestProperty("Accept","application/json")
                key?.let{setRequestProperty("Idempotency-Key",it)}
                if(body!=null) {doOutput=true;setFixedLengthStreamingMode(body.size);setRequestProperty("Content-Type",type)}
            }
            if(body!=null)connection.outputStream.use{it.write(body)}
            val status=connection.responseCode
            val stream=if(status in 200..299)connection.inputStream else connection.errorStream
            val text=stream?.use{String(it.readUpTo(1_048_577),Charsets.UTF_8)}?:""
            if(text.length>1_048_576)return@withContext AppResult.Failure(AppError.InvalidPayload)
            if(status !in 200..299) {
                val error=when(status) {401,403->AppError.Auth;413->AppError.Unavailable;415,422->AppError.InvalidPayload
                    400->AppError.InvalidInput;404->AppError.NotFound;409->AppError.InvalidInput;429->AppError.RateLimited;507->AppError.Storage;else->AppError.Network}
                return@withContext AppResult.Failure(error,when(status){
                    413 -> "图片超过大小限制"
                    507 -> "实景服务器存储已满，请稍后再试"
                    else -> error.defaultMessage
                })
            }
            AppResult.Success(JSONObject(text))
        } catch(e:SocketTimeoutException) { AppResult.Failure(AppError.Timeout) }
          catch(e:IOException) { AppResult.Failure(AppError.Network) }
          catch(e:org.json.JSONException) { AppResult.Failure(AppError.InvalidPayload) }
        finally { connection?.disconnect() }
    }
    private fun encode(value:String)=URLEncoder.encode(value,"UTF-8").replace("+","%20")
    /** InputStream.readNBytes is unavailable on API30; cap allocation using the baseline read API. */
    private fun java.io.InputStream.readUpTo(limit:Int):ByteArray {
        val result=ByteArrayOutputStream();val buffer=ByteArray(8192)
        while(result.size()<limit) {
            val count=read(buffer,0,minOf(buffer.size,limit-result.size()))
            if(count<0)break
            result.write(buffer,0,count)
        }
        return result.toByteArray()
    }
    private fun JSONObject.nullableText(key:String)=if(isNull(key))null else getString(key)
    private fun resource(j:JSONObject)=ImageResource(j.getString("id"),j.getString("cityId"),j.nullableText("caption"),
        j.nullableText("thumbnailUrl"),j.nullableText("imageUrl"),j.getLong("urlExpiresAt"),j.getLong("createdAt"),
        j.getInt("width"),j.getInt("height"),j.getString("mimeType"),j.getLong("sizeBytes"))
}

private class InvalidPhoto(message: String) : Exception(message)

// ========================================================================
// 4. 加载服务端返回的图片内容
// ========================================================================

/** Loads only same-origin signed resources, with bounded bytes and sampled bitmap decoding. */
object SignedImageLoader {
    suspend fun load(url:String,baseUrl:String):Bitmap?=withContext(Dispatchers.IO) {
        var connection:HttpURLConnection?=null
        try {
            val origin=URI(baseUrl);val target=URI(url)
            if(origin.scheme!=target.scheme || origin.host!=target.host || origin.port!=target.port)return@withContext null
            connection=URL(url).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects=false;connection.connectTimeout=10_000;connection.readTimeout=15_000
            if(connection.responseCode!=200)return@withContext null
            val bytes=connection.inputStream.use { stream ->
                val output=ByteArrayOutputStream();val buffer=ByteArray(8192)
                while(true) {
                    val count=stream.read(buffer);if(count<0)break
                    if(output.size()+count>20*1024*1024)return@withContext null
                    output.write(buffer,0,count)
                };output.toByteArray()
            }
            val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
            var sample=1;while(bounds.outWidth/sample>1024 || bounds.outHeight/sample>1024)sample*=2
            BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample})
        } catch(e:java.io.IOException) { null }
          catch(e:IllegalArgumentException) { null }
        finally {connection?.disconnect()}
    }
}

// ========================================================================
// 5. 图片接口与未配置提示
// ========================================================================

/**
 * ============================================================================
 * 队友接口 1：服务器图片共享（需求 6.5 API-017—019，FR-014—016）
 * ============================================================================
 * 责任人：服务器端与实景图片共享模块。
 *
 * 实现要求：
 * - 按 6.5 的 HTTP 契约实现本接口（multipart 上传 + 幂等键、同城分页、详情）；
 * - 只消费 [CityRef]，不维护天气数据；
 * - 401 映射 Auth、413 映射 Unavailable(caption 提示改为「图片过大」)、429 映射 RateLimited；
 * - 图片展示库（如 Coil）版本需与现有 Compose 版本一起核验后再引入。
 *
 * 交付后只需把 [UnconfiguredImageRepository] 换成实现类，UI 无需改动。
 */
interface ImageRepository {
    suspend fun uploadImage(city: CityRef, image: UploadImage, idempotencyKey: String): AppResult<ImageResource>

    suspend fun listImages(cityId: String, cursor: String? = null, limit: Int = 20): AppResult<ImagePage>

    suspend fun getImageDetail(imageId: String): AppResult<ImageResource>
}

/** 占位实现：能力未接入时所有调用返回 Unavailable，UI 显示「图片共享功能待接入」。 */
class UnconfiguredImageRepository : ImageRepository {
    override suspend fun uploadImage(city: CityRef, image: UploadImage, idempotencyKey: String): AppResult<ImageResource> =
        AppResult.Failure(AppError.Unavailable, "图片服务器尚未配置")

    override suspend fun listImages(cityId: String, cursor: String?, limit: Int): AppResult<ImagePage> =
        AppResult.Failure(AppError.Unavailable, "图片服务器尚未配置")

    override suspend fun getImageDetail(imageId: String): AppResult<ImageResource> =
        AppResult.Failure(AppError.Unavailable, "图片服务器尚未配置")
}
