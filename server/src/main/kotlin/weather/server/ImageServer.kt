package weather.server

import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.routing.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.utils.io.jvm.javaio.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray
import java.nio.file.Files
import java.sql.DriverManager
import java.util.UUID
import java.util.Base64
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.imageio.ImageIO
import java.io.ByteArrayInputStream
import java.nio.file.Path

/** Run locally now; later deploy the same distribution with server environment variables. */
fun main() {
    val token=System.getenv("IMAGE_TOKENS")?.takeIf{it.isNotBlank()}?:error("Set IMAGE_TOKENS")
    val secret=System.getenv("IMAGE_SIGNING_SECRET")?.takeIf{it.length>=32}?:error("Set IMAGE_SIGNING_SECRET (at least 32 characters)")
    val port=(System.getenv("PORT")?:"8080").toInt()
    val host=System.getenv("IMAGE_BIND_HOST")?:"127.0.0.1"
    val base=System.getenv("IMAGE_PUBLIC_BASE_URL")?:"http://127.0.0.1:$port"
    val expiry=System.getenv("IMAGE_TOKEN_EXPIRES_AT")?.toLong()?:System.currentTimeMillis()+86_400_000L
    val allowGuests = System.getenv("IMAGE_ALLOW_GUESTS") == "true"
    imageServer(Path.of(System.getenv("IMAGE_DATA_DIR")?:"data"),token,secret,port,host,base,
        tokenExpiresAt=expiry, allowGuests=allowGuests).start(wait=true)
}

/** Standalone server; Android build and toolchain remain unchanged. */
fun imageServer(directory:Path, token:String, signingSecret:String, port:Int, host:String="127.0.0.1",
    publicBaseUrl:String="http://127.0.0.1:$port", clock:()->Long=System::currentTimeMillis,
    tokenExpiresAt:Long=clock()+86_400_000L,
    allowGuests:Boolean=false) =
    embeddedServer(CIO,host=host,port=port) {
        val store=ImageStore(directory, maxStorageBytes = if (allowGuests) 2L * 1024 * 1024 * 1024 else null)
        val guestSessions = if (allowGuests) GuestImageSessions(signingSecret, clock) else null
        val inviteTokens = token.split(',').filter { it.isNotBlank() }.toSet()
        val uploadCounts=mutableMapOf<String,Int>()
        var uploadWindow = -1L
        suspend fun account(call: ApplicationCall): String? {
            val supplied = call.bearerToken()
            val owner = when {
                supplied == null -> null
                supplied in inviteTokens && clock() < tokenExpiresAt -> sha256("Bearer $supplied".toByteArray())
                else -> guestSessions?.subject(supplied)?.let { "guest:$it" }
            }
            if (owner == null) call.error(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
            return owner
        }
        fun external(resource:JSONObject):JSONObject {
            val id=resource.getString("id");val expiry=clock()+900_000
            fun url(kind:String)="$publicBaseUrl/api/v1/images/$id/content?kind=$kind&expires=$expiry&signature=${signature(signingSecret,"$id:$kind:$expiry")}"
            return resource.put("imageUrl",url("full")).put("thumbnailUrl",url("thumb")).put("urlExpiresAt",expiry)
        }
        monitor.subscribe(ApplicationStopped) { store.close() }
        routing {
            if (guestSessions != null) {
                post("/api/v1/guest-sessions") {
                    call.response.header(HttpHeaders.CacheControl, "no-store")
                    val session = guestSessions.issue(call.bearerToken())
                    call.respondText(JSONObject().put("token", session).toString(), ContentType.Application.Json, HttpStatusCode.Created)
                }
            }
            post("/api/v1/images") {
                val owner = account(call) ?: return@post
                val allowed=synchronized(uploadCounts) {
                    val window=clock()/60_000
                    if (window != uploadWindow) {
                        uploadCounts.clear()
                        uploadWindow = window
                    }
                    val previous=uploadCounts[owner] ?: 0
                    if(previous>=10)false else {uploadCounts[owner]=previous+1;true}
                }
                if(!allowed) {call.response.header(HttpHeaders.RetryAfter,"60");call.error(HttpStatusCode.TooManyRequests,"RATE_LIMITED");return@post}
                try { withContext(Dispatchers.IO) {
                    var city:JSONObject?=null
                    var bytes:ByteArray?=null
                    var caption:String?=null
                    call.receiveMultipart(formFieldLimit=6L*1024*1024).forEachPart { part ->
                        try {
                            when(part) {
                                is PartData.FormItem -> when(part.name) {
                                    "cityRef" -> city=JSONObject(part.value)
                                    "caption" -> caption=part.value
                                }
                                is PartData.FileItem -> if(part.name=="file") bytes=part.provider().toInputStream().use{it.readNBytes(5*1024*1024+1)}
                                else -> Unit
                            }
                        } finally { part.dispose() }
                    }
                    if(city==null || bytes==null) throw ImageProblem(400,"INVALID_INPUT")
                    validateCity(city!!)
                    if(caption!=null && caption!!.length>200)throw ImageProblem(400,"INVALID_CAPTION")
                    if(bytes!!.size>5*1024*1024) throw ImageProblem(413,"FILE_TOO_LARGE")
                    val key=call.request.headers["Idempotency-Key"]?.takeIf{it.isNotBlank() && it.length<=128}
                        ?: throw ImageProblem(400,"INVALID_IDEMPOTENCY_KEY")
                    val resource=store.save(city!!,bytes!!,caption,owner,key)
                    call.respondText(external(resource).toString(),ContentType.Application.Json,HttpStatusCode.Created)
                } } catch(e:ImageProblem) { call.error(HttpStatusCode.fromValue(e.status),e.code) }
                  catch(e:org.json.JSONException) { call.error(HttpStatusCode.BadRequest,"INVALID_CITY") }
                  catch(e:java.sql.SQLException) { call.error(HttpStatusCode.InternalServerError,"STORAGE_ERROR") }
                  catch(e:java.io.IOException) { call.error(HttpStatusCode.InternalServerError,"STORAGE_ERROR") }
            }
            get("/api/v1/cities/{cityId}/images") {
                if (account(call) == null) return@get
                try {
                val limit=call.request.queryParameters["limit"]?.let { it.toIntOrNull() ?: throw ImageProblem(400,"INVALID_LIMIT") }?:20
                if(limit !in 1..50) throw ImageProblem(400,"INVALID_LIMIT")
                val (result,next)=withContext(Dispatchers.IO) { store.list(call.parameters["cityId"]!!,limit,call.request.queryParameters["cursor"]) }
                for(i in 0 until result.length()) external(result.getJSONObject(i))
                call.respondText(JSONObject().put("items",result).put("nextCursor",next?:JSONObject.NULL).toString(),ContentType.Application.Json)
                } catch(e:ImageProblem) { call.error(HttpStatusCode.fromValue(e.status),e.code) }
            }
            get("/api/v1/images/{imageId}") {
                if (account(call) == null) return@get
                try {
                    val resource=withContext(Dispatchers.IO) { store.resource(call.parameters["imageId"]!!) }
                    call.respondText(external(resource).toString(),ContentType.Application.Json)
                } catch(e:ImageProblem) { call.error(HttpStatusCode.fromValue(e.status),e.code) }
            }
            get("/api/v1/images/{imageId}/content") {
                val id=call.parameters["imageId"]!!
                val kind=call.request.queryParameters["kind"]
                val expiry=call.request.queryParameters["expires"]?.toLongOrNull()
                val sig=call.request.queryParameters["signature"]?:""
                if(kind !in setOf("full","thumb") || expiry==null || expiry<=clock() ||
                    !MessageDigest.isEqual(sig.toByteArray(),signature(signingSecret,"$id:$kind:$expiry").toByteArray())) {
                    call.error(HttpStatusCode.Forbidden,"RESOURCE_URL_INVALID");return@get
                }
                try {
                    val file=withContext(Dispatchers.IO) { store.file(id,kind=="thumb") }
                    call.response.header(HttpHeaders.CacheControl,"private, max-age=0, no-store")
                    call.respondFile(file.toFile())
                } catch(e:ImageProblem) { call.error(HttpStatusCode.fromValue(e.status),e.code) }
            }
        }
    }

private class ImageProblem(val status:Int,val code:String):RuntimeException(code)
private fun validateCity(city:JSONObject) {
    try {
        val provider=city.getString("provider");val id=city.getString("providerCityId")
        require(provider.isNotBlank() && id.isNotBlank() && city.getString("id")=="$provider:$id")
        require(city.getString("name").isNotBlank() && city.toString().length<=8192)
        require(city.getDouble("latitude") in -90.0..90.0 && city.getDouble("longitude") in -180.0..180.0)
        java.time.ZoneId.of(city.getString("timezone"))
    } catch(e:Exception) { throw ImageProblem(400,"INVALID_CITY") }
}
private fun sha256(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
internal fun signature(secret:String,text:String):String = Mac.getInstance("HmacSHA256").run {
    init(SecretKeySpec(secret.toByteArray(),"HmacSHA256"));doFinal(text.toByteArray()).joinToString(""){"%02x".format(it)}
}
private suspend fun ApplicationCall.error(status:HttpStatusCode,code:String) = respondText(
    JSONObject().put("error",JSONObject().put("code",code).put("message",code)
        .put("requestId",UUID.randomUUID().toString()).put("retryable",status.value>=500)).toString(),ContentType.Application.Json,status)
private fun ApplicationCall.bearerToken(): String? =
    request.headers[HttpHeaders.Authorization]?.takeIf { it.startsWith("Bearer ") }?.removePrefix("Bearer ")

/** SQLite metadata and files have independent configurable persistence paths. */
private class ImageStore(private val directory:Path, private val maxStorageBytes: Long?):AutoCloseable {
    private val db=run {
        Files.createDirectories(directory.resolve("images"))
        DriverManager.getConnection("jdbc:sqlite:${directory.resolve("weather_server.db").toAbsolutePath()}")
    }
    init { db.createStatement().use { it.executeUpdate("""CREATE TABLE IF NOT EXISTS images(
        image_id TEXT PRIMARY KEY,city_id TEXT NOT NULL,city_ref_json TEXT NOT NULL,
        storage_key TEXT NOT NULL,mime_type TEXT NOT NULL,size_bytes INTEGER NOT NULL,
        width INTEGER NOT NULL,height INTEGER NOT NULL,caption TEXT,created_at INTEGER NOT NULL,
        uploader_session_id TEXT NOT NULL,idempotency_key TEXT NOT NULL,sha256 TEXT NOT NULL,
        thumbnail_key TEXT NOT NULL,UNIQUE(uploader_session_id,idempotency_key))""") } }
    @Synchronized fun save(city:JSONObject,bytes:ByteArray,caption:String?,owner:String,key:String):JSONObject {
        val hash=sha256(bytes+city.toString().toByteArray()+(caption?:"").toByteArray())
        db.prepareStatement("SELECT image_id,sha256 FROM images WHERE uploader_session_id=? AND idempotency_key=?").use { s ->
            s.setString(1,owner);s.setString(2,key)
            s.executeQuery().use { r -> if(r.next()) {
                if(r.getString(2)!=hash) throw ImageProblem(409,"IDEMPOTENCY_CONFLICT")
                return resource(r.getString(1))
            } }
        }
        if (maxStorageBytes != null && Files.getFileStore(directory).usableSpace < 512L * 1024 * 1024) {
            throw ImageProblem(507, "STORAGE_FULL")
        }
        val id=UUID.randomUUID().toString()
        try { ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { input ->
            val readers=ImageIO.getImageReaders(input)
            if(!readers.hasNext())throw ImageProblem(422,"INVALID_IMAGE")
            val reader=readers.next()
            try {
                reader.input=input
                val width=reader.getWidth(0);val height=reader.getHeight(0)
                if(width<=0 || height<=0 || width.toLong()*height>16_000_000)throw ImageProblem(422,"INVALID_IMAGE")
                if(reader.formatName.lowercase() !in setOf("png","jpeg","webp"))throw ImageProblem(415,"UNSUPPORTED_IMAGE")
            } finally { reader.dispose() }
        } } catch(e:java.io.IOException) { throw ImageProblem(422,"INVALID_IMAGE") }
        val image=try { ImageIO.read(ByteArrayInputStream(bytes)) } catch(e:java.io.IOException) { null }
            ?: throw ImageProblem(422,"INVALID_IMAGE")
        val file=directory.resolve("images/$id.png")
        val thumb=directory.resolve("images/$id-thumb.png")
        var registered = false
        try {
            if (!ImageIO.write(image, "png", file.toFile())) throw java.io.IOException("PNG encoder unavailable")
            val scale = minOf(1.0, 320.0 / maxOf(image.width, image.height))
            val thumbnail = java.awt.image.BufferedImage(
                maxOf(1, (image.width * scale).toInt()),
                maxOf(1, (image.height * scale).toInt()),
                java.awt.image.BufferedImage.TYPE_INT_RGB,
            )
            thumbnail.createGraphics().let { graphics ->
                try { graphics.drawImage(image, 0, 0, thumbnail.width, thumbnail.height, null) }
                finally { graphics.dispose() }
            }
            if (!ImageIO.write(thumbnail, "png", thumb.toFile())) throw java.io.IOException("PNG encoder unavailable")
            if (maxStorageBytes != null) {
                val bytesOnDisk = Files.list(directory.resolve("images")).use { files ->
                    files.filter { Files.isRegularFile(it) }.mapToLong { Files.size(it) }.sum()
                }
                if (bytesOnDisk > maxStorageBytes) throw ImageProblem(507, "STORAGE_FULL")
            }
            val created = System.currentTimeMillis()
            db.prepareStatement("INSERT INTO images VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)").use { statement ->
                listOf(id, city.getString("id"), city.toString(), file.fileName.toString(), "image/png", Files.size(file),
                    image.width, image.height, caption, created, owner, key, hash, thumb.fileName.toString())
                    .forEachIndexed { i, value -> statement.setObject(i + 1, value) }
                statement.executeUpdate()
                registered = true
            }
        } finally {
            if (!registered) {
                runCatching { Files.deleteIfExists(file) }
                runCatching { Files.deleteIfExists(thumb) }
            }
        }
        return resource(id)
    }
    @Synchronized fun list(cityId:String,limit:Int,cursor:String?):Pair<JSONArray,String?> {
        val boundary=cursor?.let { try {
            if(it.length>512)throw IllegalArgumentException()
            JSONObject(String(Base64.getUrlDecoder().decode(it))).also { j ->
                require(j.getString("city")==cityId);j.getLong("time");j.getString("id")
            }
        } catch(e:Exception) { throw ImageProblem(400,"INVALID_CURSOR") } }
        val sql="SELECT image_id,created_at FROM images WHERE city_id=?"+
            (if(boundary!=null)" AND (created_at<? OR (created_at=? AND image_id<?))" else "")+
            " ORDER BY created_at DESC,image_id DESC LIMIT ?"
        val records=db.prepareStatement(sql).use { s ->
            s.setString(1,cityId)
            if(boundary!=null) { s.setLong(2,boundary.getLong("time"));s.setLong(3,boundary.getLong("time"));s.setString(4,boundary.getString("id")) }
            s.setInt(if(boundary!=null)5 else 2,limit+1)
            s.executeQuery().use { r -> buildList { while(r.next())add(r.getString(1) to r.getLong(2)) } }
        }
        val visible=records.take(limit)
        val next=if(records.size<=limit)null else visible.last().let { (id,time) ->
            Base64.getUrlEncoder().withoutPadding().encodeToString(JSONObject().put("city",cityId).put("time",time).put("id",id).toString().toByteArray())
        }
        return JSONArray().apply {visible.forEach{put(resource(it.first))}} to next
    }
    @Synchronized fun resource(id:String):JSONObject = db.prepareStatement("SELECT * FROM images WHERE image_id=?").use { s ->
        s.setString(1,id);s.executeQuery().use { r ->
            if(!r.next()) throw ImageProblem(404,"IMAGE_NOT_FOUND")
            JSONObject().put("id",id).put("cityId",r.getString("city_id")).put("caption",r.getString("caption"))
                .put("createdAt",r.getLong("created_at")).put("width",r.getInt("width")).put("height",r.getInt("height"))
                .put("mimeType",r.getString("mime_type")).put("sizeBytes",r.getLong("size_bytes"))
        }
    }
    @Synchronized fun file(id:String,thumbnail:Boolean):Path = db.prepareStatement("SELECT storage_key,thumbnail_key FROM images WHERE image_id=?").use { s ->
        s.setString(1,id);s.executeQuery().use { r ->
            if(!r.next()) throw ImageProblem(404,"IMAGE_NOT_FOUND")
            directory.resolve("images").resolve(r.getString(if(thumbnail)2 else 1)).also { if(!Files.isRegularFile(it))throw ImageProblem(404,"IMAGE_NOT_FOUND") }
        }
    }
    override fun close()=db.close()
}
