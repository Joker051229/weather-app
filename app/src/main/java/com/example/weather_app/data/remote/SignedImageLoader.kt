package com.example.weather_app.data.remote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.io.ByteArrayOutputStream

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
