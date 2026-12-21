package weather.server

import org.junit.Test
import org.junit.Assert.*
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.io.ByteArrayOutputStream
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import org.json.JSONObject

/** Real HTTP requests and a real temporary SQLite/file store, never mocked internals. */
class ImageHttpTest {
    private val client=HttpClient.newHttpClient()
    private val city="""{"id":"openmeteo:1","provider":"openmeteo","providerCityId":"1","name":"杭州","latitude":30.0,"longitude":120.0,"timezone":"Asia/Shanghai"}"""
    private fun photo(width:Int=20,height:Int=10):ByteArray=ByteArrayOutputStream().also { ImageIO.write(BufferedImage(width,height,BufferedImage.TYPE_INT_RGB),"png",it) }.toByteArray()
    private fun upload(base:String,bytes:ByteArray=photo(),key:String="test-key",auth:String="test-token",cityRef:String=city) : HttpResponse<String> {
        val boundary="test-boundary"
        val body=ByteArrayOutputStream().apply {
            write("--$boundary\r\nContent-Disposition: form-data; name=\"cityRef\"\r\n\r\n$cityRef\r\n".toByteArray())
            write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"photo.png\"\r\nContent-Type: image/png\r\n\r\n".toByteArray())
            write(bytes);write("\r\n--$boundary--\r\n".toByteArray())
        }.toByteArray()
        return client.send(HttpRequest.newBuilder(URI("$base/api/v1/images"))
            .header("Authorization","Bearer $auth").header("Idempotency-Key",key)
            .header("Content-Type","multipart/form-data; boundary=$boundary")
            .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build(),HttpResponse.BodyHandlers.ofString())
    }
    private fun get(url:String)=client.send(HttpRequest.newBuilder(URI(url)).header("Authorization","Bearer test-token").build(),HttpResponse.BodyHandlers.ofString())
    @Test fun uploadFailureDoesNotLeaveUnregisteredFiles() {
        val directory = Files.createTempDirectory("image-save-failure-")
        val port = ServerSocket(0).use { it.localPort }
        val server = imageServer(directory, "test-token", "test-signing-secret", port).start(false)
        try {
            val base = "http://127.0.0.1:$port"
            java.sql.DriverManager.getConnection("jdbc:sqlite:${directory.resolve("weather_server.db")}").use { db ->
                db.createStatement().use {
                    it.execute("CREATE TRIGGER fail_image_insert BEFORE INSERT ON images BEGIN SELECT RAISE(ABORT, 'test'); END")
                    assertEquals(500, upload(base).statusCode())
                    val count = Files.list(directory.resolve("images")).use { files -> files.count() }
                    assertEquals(0L, count)
                    it.execute("DROP TRIGGER fail_image_insert")
                    assertEquals(201, upload(base).statusCode())
                }
            }
        } finally {
            server.stop(100, 1000)
            directory.toFile().deleteRecursively()
        }
    }

    @Test fun twoAutomaticSessionsShareImagesAndRenewWithoutDuplicatingUploads() {
        val directory = Files.createTempDirectory("image-guests-")
        val port = ServerSocket(0).use { it.localPort }
        val now = java.util.concurrent.atomic.AtomicLong(2_000_000)
        val server = imageServer(directory, "test-token", "test-signing-secret", port,
            clock = now::get, allowGuests = true).start(false)
        try {
            val base = "http://127.0.0.1:$port"
            fun session(previous: String? = null): String {
                val request = HttpRequest.newBuilder(URI("$base/api/v1/guest-sessions"))
                previous?.let { request.header("Authorization", "Bearer $it") }
                val result = client.send(request.POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString())
                assertEquals(201, result.statusCode())
                return JSONObject(result.body()).getString("token")
            }
            val uploader = session()
            val viewer = session()
            val original = upload(base, auth = uploader)
            assertEquals(201, original.statusCode())
            val id = JSONObject(original.body()).getString("id")
            val list = client.send(HttpRequest.newBuilder(URI("$base/api/v1/cities/openmeteo%3A1/images"))
                .header("Authorization", "Bearer $viewer").build(), HttpResponse.BodyHandlers.ofString())
            assertEquals(id, JSONObject(list.body()).getJSONArray("items").getJSONObject(0).getString("id"))
            now.addAndGet(86_400_001)
            assertEquals(401, upload(base, auth = uploader).statusCode())
            val retried = upload(base, auth = session(uploader))
            assertEquals(id, JSONObject(retried.body()).getString("id"))
        } finally {
            server.stop(100, 1000)
            directory.toFile().deleteRecursively()
        }
    }
    @Test fun anotherAuthorizedSessionCanViewTheSameCityPhoto() {
        val dir=Files.createTempDirectory("image-shared-");val port=ServerSocket(0).use{it.localPort}
        val server=imageServer(dir,"test-token,viewer-token","test-signing-secret",port).start(false)
        try {
            val base="http://127.0.0.1:$port";val id=JSONObject(upload(base).body()).getString("id")
            val response=HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI("$base/api/v1/cities/openmeteo%3A1/images"))
                .header("Authorization","Bearer viewer-token").build(),HttpResponse.BodyHandlers.ofString())
            assertEquals(id,JSONObject(response.body()).getJSONArray("items").getJSONObject(0).getString("id"))
        } finally {server.stop(100,1000);dir.toFile().deleteRecursively()}
    }
    @Test fun truncatedPngReturnsInvalidImageInsteadOfServerError() {
        val dir=Files.createTempDirectory("image-truncated-");val port=ServerSocket(0).use{it.localPort}
        val server=imageServer(dir,"test-token","test-signing-secret",port).start(false)
        try { assertEquals(422,upload("http://127.0.0.1:$port",photo().copyOf(8)).statusCode()) }
        finally { server.stop(100,1000);dir.toFile().deleteRecursively() }
    }
    @Test fun expiredSessionCannotReadImageMetadata() {
        val dir=Files.createTempDirectory("image-session-");val port=ServerSocket(0).use{it.localPort}
        val clock=java.util.concurrent.atomic.AtomicLong(2_000_000)
        val server=imageServer(dir,"test-token","test-signing-secret",port,clock=clock::get).start(false)
        try {
            val base="http://127.0.0.1:$port";val id=JSONObject(upload(base).body()).getString("id")
            clock.addAndGet(86_400_001)
            assertEquals(401,get("$base/api/v1/images/$id").statusCode())
        } finally { server.stop(100,1000);dir.toFile().deleteRecursively() }
    }
    @Test fun signedResourceRejectsTamperingAndExpiry() {
        val dir=Files.createTempDirectory("image-signature-");val port=ServerSocket(0).use{it.localPort}
        val clock=java.util.concurrent.atomic.AtomicLong(2_000_000)
        val server=imageServer(dir,"test-token","test-signing-secret",port,clock=clock::get).start(false)
        try {
            val url=JSONObject(upload("http://127.0.0.1:$port").body()).getString("imageUrl")
            fun status(target:String)=client.send(HttpRequest.newBuilder(URI(target)).build(),HttpResponse.BodyHandlers.ofByteArray()).statusCode()
            assertEquals(200,status(url))
            assertEquals(403,status(url.replace("kind=full","kind=thumb")))
            clock.addAndGet(900_000)
            assertEquals(403,status(url))
        } finally { server.stop(100,1000);dir.toFile().deleteRecursively() }
    }
    @Test fun sessionCannotUploadMoreThanTenPhotosPerMinute() {
        val dir=Files.createTempDirectory("image-rate-");val port=ServerSocket(0).use{it.localPort}
        val server=imageServer(dir,"test-token","test-signing-secret",port).start(false)
        try {
            val base="http://127.0.0.1:$port"
            repeat(10){assertEquals(201,upload(base,key="rate-$it").statusCode())}
            assertEquals(429,upload(base,key="rate-eleven").statusCode())
        } finally { server.stop(100,1000);dir.toFile().deleteRecursively() }
    }
    @Test fun webpPhotoIsDecodedAndPublishedAsSanitizedImage() {
        val dir=Files.createTempDirectory("image-webp-");val port=ServerSocket(0).use{it.localPort}
        val server=imageServer(dir,"test-token","test-signing-secret",port).start(false)
        try {
            val bytes=javaClass.getResourceAsStream("/weather.webp")!!.use{it.readBytes()}
            assertEquals(201,upload("http://127.0.0.1:$port",bytes).statusCode())
        } finally { server.stop(100,1000);dir.toFile().deleteRecursively() }
    }
    @Test fun mismatchedCityIdentityIsRejected() {
        val dir=Files.createTempDirectory("image-city-");val port=ServerSocket(0).use{it.localPort}
        val server=imageServer(dir,"test-token","test-signing-secret",port).start(false)
        try {
            val invalid=JSONObject(city).put("id","openmeteo:another-city").toString()
            assertEquals(400,upload("http://127.0.0.1:$port",cityRef=invalid).statusCode())
        } finally { server.stop(100,1000);dir.toFile().deleteRecursively() }
    }
    @Test fun thumbnailIsActuallySmallerThanOriginalPhoto() {
        val dir=Files.createTempDirectory("image-thumb-");val port=ServerSocket(0).use{it.localPort}
        val server=imageServer(dir,"test-token","test-signing-secret",port).start(false)
        try {
            val uploaded=JSONObject(upload("http://127.0.0.1:$port",photo(640,480)).body())
            val response=client.send(HttpRequest.newBuilder(URI(uploaded.getString("thumbnailUrl"))).build(),HttpResponse.BodyHandlers.ofByteArray())
            val thumbnail=ImageIO.read(java.io.ByteArrayInputStream(response.body()))
            assertEquals(320,thumbnail.width);assertEquals(240,thumbnail.height)
        } finally { server.stop(100,1000);dir.toFile().deleteRecursively() }
    }
    @Test fun excessivePixelDimensionsAreRejectedBeforePublishing() {
        val dir=Files.createTempDirectory("image-pixels-");val port=ServerSocket(0).use{it.localPort}
        val server=imageServer(dir,"test-token","test-signing-secret",port).start(false)
        try { assertEquals(422,upload("http://127.0.0.1:$port",photo(4001,4000)).statusCode()) }
        finally { server.stop(100,1000);dir.toFile().deleteRecursively() }
    }
    @Test fun oversizedImageIsRejectedEvenWhenPngHeaderIsValid() {
        val dir=Files.createTempDirectory("image-size-");val port=ServerSocket(0).use{it.localPort}
        val server=imageServer(dir,"test-token","test-signing-secret",port).start(false)
        try { assertEquals(413,upload("http://127.0.0.1:$port",photo()+ByteArray(5*1024*1024)).statusCode()) }
        finally { server.stop(100,1000);dir.toFile().deleteRecursively() }
    }
    @Test fun cityPaginationReturnsEachPhotoOnce() {
        val dir=Files.createTempDirectory("image-pages-");val port=ServerSocket(0).use{it.localPort}
        val server=imageServer(dir,"test-token","test-signing-secret",port).start(false)
        try {
            val base="http://127.0.0.1:$port"
            val ids=(1..3).map{JSONObject(upload(base,key="key-$it").body()).getString("id")}.toSet()
            val seen=mutableListOf<String>();var cursor:String?=null
            do {
                val page=JSONObject(get("$base/api/v1/cities/openmeteo%3A1/images?limit=1"+(cursor?.let{"&cursor=$it"}?:"")).body())
                val items=page.getJSONArray("items");assertEquals(1,items.length())
                seen+=items.getJSONObject(0).getString("id")
                cursor=if(page.isNull("nextCursor"))null else page.getString("nextCursor")
            } while(cursor!=null && seen.size<5)
            assertEquals(3,seen.size);assertEquals(ids,seen.toSet())
        } finally { server.stop(100,1000);dir.toFile().deleteRecursively() }
    }
    @Test fun photoAndDetailRemainReadableAfterServerRestart() {
        val dir=Files.createTempDirectory("image-restart-");val port=ServerSocket(0).use{it.localPort}
        val base="http://127.0.0.1:$port"
        var server=imageServer(dir,"test-token","test-signing-secret",port).start(false)
        try {
            val id=JSONObject(upload(base).body()).getString("id")
            server.stop(100,1000)
            server=imageServer(dir,"test-token","test-signing-secret",port).start(false)
            val detail=get("$base/api/v1/images/$id")
            assertEquals(200,detail.statusCode())
            val url=JSONObject(detail.body()).getString("imageUrl")
            val photo=client.send(HttpRequest.newBuilder(URI(url)).build(),HttpResponse.BodyHandlers.ofByteArray())
            assertEquals(200,photo.statusCode())
            assertEquals(20,ImageIO.read(java.io.ByteArrayInputStream(photo.body())).width)
        } finally { server.stop(100,1000);dir.toFile().deleteRecursively() }
    }
    @Test fun retryingSameUploadKeyDoesNotPublishADuplicate() {
        val dir=Files.createTempDirectory("image-idempotent-");val port=ServerSocket(0).use{it.localPort}
        val server=imageServer(dir,"test-token","test-signing-secret",port).start(false)
        try {
            val base="http://127.0.0.1:$port"
            val first=JSONObject(upload(base).body())
            val retry=JSONObject(upload(base).body())
            assertEquals(first.getString("id"),retry.getString("id"))
            assertEquals(1,JSONObject(get("$base/api/v1/cities/openmeteo%3A1/images").body()).getJSONArray("items").length())
        } finally { server.stop(100,1000);dir.toFile().deleteRecursively() }
    }
    @Test fun fakePngIsRejectedWithoutPublishingAnImage() {
        val dir=Files.createTempDirectory("image-type-");val port=ServerSocket(0).use{it.localPort}
        val server=imageServer(dir,"test-token","test-signing-secret",port).start(false)
        try {
            val base="http://127.0.0.1:$port"
            assertEquals(422,upload(base,"not an image".toByteArray()).statusCode())
            assertEquals(0,JSONObject(get("$base/api/v1/cities/openmeteo%3A1/images").body()).getJSONArray("items").length())
        } finally { server.stop(100,1000);dir.toFile().deleteRecursively() }
    }
    @Test fun unauthenticatedUploadCannotCreateASharedPhoto() {
        val dir=Files.createTempDirectory("image-auth-");val port=ServerSocket(0).use{it.localPort}
        val server=imageServer(dir,"test-token","test-signing-secret",port).start(false)
        try { assertEquals(401,upload("http://127.0.0.1:$port",auth="wrong").statusCode()) }
        finally { server.stop(100,1000);dir.toFile().deleteRecursively() }
    }
    @Test fun uploadedPhotoCanBeListedByAnotherClient() {
        val dir=Files.createTempDirectory("image-http-")
        val port=ServerSocket(0).use{it.localPort}
        val server=imageServer(dir,"test-token","test-signing-secret",port).start(false)
        try {
            val base="http://127.0.0.1:$port"
            val response=upload(base)
            assertEquals(201,response.statusCode())
            val resource=JSONObject(response.body())
            val listed=JSONObject(get("$base/api/v1/cities/openmeteo%3A1/images").body()).getJSONArray("items")
            assertEquals(resource.getString("id"),listed.getJSONObject(0).getString("id"))
        } finally { server.stop(100,1000);dir.toFile().deleteRecursively() }
    }
}
