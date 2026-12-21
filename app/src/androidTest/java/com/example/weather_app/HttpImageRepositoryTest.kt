package com.example.weather_app

import android.graphics.Bitmap
import android.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import com.example.weather_app.core.getOrThrow
import com.example.weather_app.data.repo.HttpImageRepository
import com.example.weather_app.model.CityRef
import com.example.weather_app.model.UploadImage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

/** Run against the real local Ktor server with `adb reverse tcp:8080 tcp:8080`. */
class HttpImageRepositoryTest {
    @Test fun phonePhotoIsUploadedInItsPreviewOrientation() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = java.io.File(context.cacheDir, "image-tests").apply { mkdirs() }
        val photo = java.io.File(directory, "rotated-phone-photo.jpg")
        try {
            val bitmap = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888)
            try {
                photo.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            } finally {
                bitmap.recycle()
            }
            ExifInterface(photo.absolutePath).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                saveAttributes()
            }
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.image-tests", photo)
            val city = CityRef("openmeteo", "android-orientation-test", "测试城市",
                latitude = 30.0, longitude = 120.0, timezone = "Asia/Shanghai")
            val writer = HttpImageRepository(context, "http://127.0.0.1:8080", "test-token")
            val uploaded = writer.uploadImage(city, UploadImage(uri.toString(), "image/jpeg", photo.length()),
                UUID.randomUUID().toString()).getOrThrow()
            assertEquals(20, uploaded.width)
            assertEquals(40, uploaded.height)
        } finally {
            photo.delete()
        }
    }

    @Test fun malformedSuccessPayloadReturnsInvalidPayloadInsteadOfCrashing() = runBlocking<Unit> {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val socket=java.net.ServerSocket(0)
        val executor=java.util.concurrent.Executors.newSingleThreadExecutor()
        val peer=executor.submit {
            socket.accept().use { connection ->
                val reader=connection.getInputStream().bufferedReader()
                while(!reader.readLine().isNullOrEmpty()) { }
                connection.getOutputStream().use {
                    it.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}".toByteArray());it.flush()
                }
            }
        }
        try {
            val result=HttpImageRepository(context,"http://127.0.0.1:${socket.localPort}","test-token").getImageDetail("missing")
            assertEquals(com.example.weather_app.core.AppError.InvalidPayload,(result as? com.example.weather_app.core.AppResult.Failure)?.error)
            peer.get(5,java.util.concurrent.TimeUnit.SECONDS)
        } finally {socket.close();executor.shutdownNow()}
    }
    @Test fun incorrectServiceTokenIsReportedAsAuth() = runBlocking<Unit> {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val result=HttpImageRepository(context,"http://127.0.0.1:8080","invalid-token").getImageDetail("missing")
        assertEquals(com.example.weather_app.core.AppError.Auth,(result as? com.example.weather_app.core.AppResult.Failure)?.error)
    }
    @Test fun missingResourceIsReportedAsNotFound() = runBlocking<Unit> {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val result=HttpImageRepository(context,"http://127.0.0.1:8080","test-token").getImageDetail("missing")
        assertEquals(com.example.weather_app.core.AppError.NotFound,(result as? com.example.weather_app.core.AppResult.Failure)?.error)
    }
    @Test fun contentUriUploadIsVisibleToAnotherRepositoryClient() = runBlocking<Unit> {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val photo=java.io.File(java.io.File(context.cacheDir,"image-tests").apply{mkdirs()},"http-image-test.png")
        Bitmap.createBitmap(40,20,Bitmap.Config.ARGB_8888).let { bitmap ->
            photo.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
        }
        val city=CityRef("openmeteo","android-contract-test","测试城市",latitude=30.0,longitude=120.0,timezone="Asia/Shanghai")
        val writer=HttpImageRepository(context,"http://127.0.0.1:8080","test-token")
        val reader=HttpImageRepository(context,"http://127.0.0.1:8080","test-token")
        try {
            val uri=androidx.core.content.FileProvider.getUriForFile(context,"${context.packageName}.image-tests",photo)
            val key=UUID.randomUUID().toString()
            val image=UploadImage(uri.toString(),"image/png",photo.length())
            val uploaded=writer.uploadImage(city,image,key).getOrThrow()
            assertEquals(uploaded.id,writer.uploadImage(city,image,key).getOrThrow().id)
            assertEquals(uploaded.id,reader.getImageDetail(uploaded.id).getOrThrow().id)
            assertEquals(true,reader.listImages(city.id).getOrThrow().items.any{it.id==uploaded.id})
        } finally { photo.delete() }
    }
}
