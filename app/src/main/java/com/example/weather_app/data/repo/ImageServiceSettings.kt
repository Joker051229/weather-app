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

/** Private endpoint configuration; the service token is encrypted using the Android Keystore. */
class ImageServiceSettings(context:Context) {
    private val prefs=context.applicationContext.getSharedPreferences("image_service",Context.MODE_PRIVATE)
    var baseUrl:String
        get()=prefs.getString("base_url","")?:""
        private set(value){prefs.edit().putString("base_url",value).apply()}
    private fun key():SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        return (store.getKey("weather-image-service",null) as? SecretKey) ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("weather-image-service",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    fun token():String { return try {
        val bytes=Base64.decode(prefs.getString("token",null)?:return "",Base64.NO_WRAP)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes.copyOfRange(0,12)))
        String(cipher.doFinal(bytes.copyOfRange(12,bytes.size)),Charsets.UTF_8)
    } catch(e:Exception) { "" } }
    fun save(context:Context,url:String,token:String) {
        HttpImageRepository(context,url.trim(),token.trim()) // Validate before replacing saved settings.
        val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key())
        val encrypted=Base64.encodeToString(cipher.iv+cipher.doFinal(token.trim().toByteArray()),Base64.NO_WRAP)
        check(prefs.edit().putString("base_url",url.trim().trimEnd('/')).putString("token",encrypted).commit())
    }

    /** One-shot handoff written via adb run-as into private cache by the local preview script. */
    internal fun importLocalPreview(context: Context) {
        if (!BuildConfig.DEBUG) return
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

/** Reads current endpoint settings for each request, so a configuration change needs no app restart. */
class ConfiguredImageRepository(private val context:Context):ImageRepository {
    private suspend fun <T> invoke(block:suspend (HttpImageRepository)->AppResult<T>):AppResult<T> {
        val settings=ImageServiceSettings(context)
        if(settings.baseUrl.isBlank() || settings.token().isBlank())return AppResult.Failure(AppError.Unavailable,"请先配置实景服务连接")
        return try {block(HttpImageRepository(context,settings.baseUrl,settings.token()))}
        catch(e:IllegalArgumentException){AppResult.Failure(AppError.InvalidInput,"服务连接设置无效")}
    }
    override suspend fun uploadImage(city:CityRef,image:UploadImage,idempotencyKey:String)=invoke{it.uploadImage(city,image,idempotencyKey)}
    override suspend fun listImages(cityId:String,cursor:String?,limit:Int)=invoke{it.listImages(cityId,cursor,limit)}
    override suspend fun getImageDetail(imageId:String)=invoke{it.getImageDetail(imageId)}
}
