package com.example.weather_app.data.repo

import android.content.Context
import android.util.Base64
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.example.weather_app.BuildConfig
import com.example.weather_app.core.*
import com.example.weather_app.model.*
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject
import java.io.File
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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
