package com.example.weather_app.data.repo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import com.example.weather_app.core.*
import com.example.weather_app.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.net.SocketTimeoutException
import java.io.IOException
import java.nio.ByteBuffer
import java.util.UUID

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
