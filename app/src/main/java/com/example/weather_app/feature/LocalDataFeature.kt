package com.example.weather_app.feature

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.weather_app.HourlyWeather
import com.example.weather_app.core.*
import com.example.weather_app.model.*
import com.example.weather_app.ui.AppGraph
import java.io.Closeable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 本地数据与 SQLite：本功能的页面、处理和数据实现集中在本文件。
 * 讲解顺序：LocalDataScreen() → LocalStore → SQLiteLocalStore → WeatherJson。
 * 公共数据结构在 model/，页面切换在 ui/WeatherApp.kt；服务端仍独立运行。
 */

// ========================================================================
// 1. 历史、清理和重新查询页面入口
// ========================================================================

private val LocalInk = Color(0xFF172B4D)
private val LocalMuted = Color(0xFF8796AA)
private val LocalBlue = Color(0xFF527DEB)
private val LocalPale = Color(0xFFEAF1FF)
private val LocalBorder = Color(0xFFE1E9F5)

/**
 * 本地数据页面：展示查询历史、重新查询入口，以及缓存/历史清理操作。
 * 所有读写通过 LocalStore，Compose 不直接执行 SQL；实际实现为 SQLiteLocalStore。
 */
@Composable
fun LocalDataScreen(graph: AppGraph, onRecall: (CityRef) -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var history by remember { mutableStateOf(emptyList<QueryHistory>()) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<ClearScope?>(null) }

    // 读取数据库中的查询记录，赋值给 Compose 状态后，列表自动更新。
    suspend fun refresh() {
        when (val result = graph.localStore.readHistory()) {
            is AppResult.Success -> history = result.value
            is AppResult.Failure -> message = result.error.defaultMessage
        }
    }

    LaunchedEffect(Unit) { refresh() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("本地数据", color = LocalInk, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("天气缓存与查询记录", color = LocalMuted, fontSize = 13.sp)
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(20.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, LocalBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    LocalStorageGlyph(Modifier.size(48.dp))
                    Text(
                        "已加载的天气可在离线时查看，并保留原更新时间。缓存超过 24 小时后，不再作为当前天气显示。",
                        color = LocalMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { confirm = ClearScope.CACHE },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("清理天气缓存", fontSize = 12.sp) }
                OutlinedButton(
                    onClick = { confirm = ClearScope.HISTORY },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("清理查询历史", fontSize = 12.sp) }
            }
        }

        message?.let { status ->
            item { Text(status, color = LocalBlue, fontSize = 12.sp) }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("最近查询", color = LocalInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("${history.size} 条", color = LocalMuted, fontSize = 12.sp)
            }
        }

        if (history.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(20.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, LocalBorder),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LocalStorageGlyph(Modifier.size(54.dp))
                        Text("还没有查询记录", color = LocalInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("成功加载天气后，记录会显示在这里。", color = LocalMuted, fontSize = 12.sp)
                    }
                }
            }
        }

        items(history, key = { it.id }) { item ->
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(20.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, LocalBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, top = 14.dp, end = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(item.city.displayLabel, color = LocalInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("${item.temperatureC?.let { "${it}°C" } ?: "温度暂无"} · ${item.source}", color = LocalMuted, fontSize = 12.sp)
                        Text(
                            java.text.SimpleDateFormat("M月d日 HH:mm", java.util.Locale.CHINA).format(java.util.Date(item.queriedAt)),
                            color = LocalMuted,
                            fontSize = 11.sp,
                        )
                    }
                    TextButton(onClick = { onRecall(item.city) }) { Text("重新查询", color = LocalBlue, fontSize = 12.sp) }
                }
            }
        }
    }

    // 先确认要清理的范围，再调用数据库；缓存与历史分开清理，保留已关注城市。
    confirm?.let { selected ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("确认清理？") },
            text = { Text("本操作只清理${if (selected == ClearScope.CACHE) "天气缓存" else "查询历史"}，保留城市列表与当前选择。") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val result = graph.localStore.clear(selected)
                        message = if (result is AppResult.Success) "清理完成" else "清理失败，请重试"
                        confirm = null
                        refresh()
                    }
                }) { Text("清理") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun LocalStorageGlyph(modifier: Modifier = Modifier) {
    Canvas(modifier.background(LocalPale, RoundedCornerShape(16.dp)).padding(11.dp)) {
        val stroke = 2.dp.toPx()
        val left = size.width * .14f
        val right = size.width * .86f
        val top = size.height * .18f
        val bottom = size.height * .82f
        drawOval(LocalBlue, topLeft = Offset(left, top), size = androidx.compose.ui.geometry.Size(right - left, size.height * .22f), style = Stroke(stroke))
        drawLine(LocalBlue, Offset(left, top + size.height * .1f), Offset(left, bottom - size.height * .1f), strokeWidth = stroke)
        drawLine(LocalBlue, Offset(right, top + size.height * .1f), Offset(right, bottom - size.height * .1f), strokeWidth = stroke)
        drawArc(LocalBlue, 0f, 180f, false, Offset(left, bottom - size.height * .22f), androidx.compose.ui.geometry.Size(right - left, size.height * .22f), style = Stroke(stroke))
        drawArc(LocalBlue, 0f, -180f, false, Offset(left, top + size.height * .2f), androidx.compose.ui.geometry.Size(right - left, size.height * .22f), style = Stroke(stroke))
    }
}

// ========================================================================
// 2. SQLite 建表、城市、缓存和历史读写
// ========================================================================

/**
 * SQLite 持久化实现：保存关注城市、当前城市设置、天气 JSON 缓存与查询历史。
 * UI → Repository → LocalStore → SQLite；数据库访问在 Dispatchers.IO 中完成。
 * 数据保存于设备私有 weather_app.db，关闭或重启应用后仍可恢复。
 */
class SQLiteLocalStore(context: Context, name: String = "weather_app.db") :
    LocalStore, Closeable {
    private val lock = Mutex()
    private val changes = MutableStateFlow(0L)
    override fun observeCities() = changes.map { readCities().getOrThrow() }
    override fun observeCurrentCityId() = changes.map { readCurrentCityId().getOrThrow() }
    private val helper = object : SQLiteOpenHelper(context.applicationContext, name, null, 1) {
        override fun onConfigure(db: SQLiteDatabase) { db.setForeignKeyConstraintsEnabled(true) }
        // 首次打开数据库时建表：cities、user_settings、weather_cache、query_history。
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("""CREATE TABLE cities(city_id TEXT PRIMARY KEY, provider TEXT NOT NULL,
                provider_city_id TEXT NOT NULL, name TEXT NOT NULL, admin_area TEXT, country_code TEXT,
                latitude REAL NOT NULL, longitude REAL NOT NULL, timezone TEXT NOT NULL,
                sort_order INTEGER NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL,
                UNIQUE(provider,provider_city_id))""")
            db.execSQL("CREATE INDEX idx_cities_sort ON cities(sort_order,created_at)")
            db.execSQL("""CREATE TABLE user_settings(settings_id INTEGER PRIMARY KEY CHECK(settings_id=1),
                current_city_id TEXT REFERENCES cities(city_id) ON DELETE SET NULL,
                comfortable_min_c REAL NOT NULL DEFAULT 15, comfortable_max_c REAL NOT NULL DEFAULT 28,
                email_masked TEXT, email_binding_status TEXT NOT NULL DEFAULT 'UNBOUND',
                email_enabled_confirmed INTEGER NOT NULL DEFAULT 0,email_subscription_revision INTEGER,
                email_last_synced_at INTEGER,updated_at INTEGER NOT NULL DEFAULT 0,
                CHECK(comfortable_min_c>=-20 AND comfortable_max_c<=45 AND comfortable_min_c<comfortable_max_c))""")
            db.execSQL("INSERT INTO user_settings(settings_id) VALUES(1)")
            db.execSQL("""CREATE TABLE weather_cache(city_id TEXT NOT NULL REFERENCES cities(city_id) ON DELETE CASCADE,
                data_kind TEXT NOT NULL, payload_json TEXT NOT NULL, schema_version INTEGER NOT NULL,
                snapshot_id TEXT NOT NULL, source TEXT NOT NULL, observed_at INTEGER NOT NULL,
                fetched_at INTEGER NOT NULL, expires_at INTEGER NOT NULL, PRIMARY KEY(city_id,data_kind))""")
            db.execSQL("CREATE INDEX idx_cache_expiry ON weather_cache(expires_at)")
            db.execSQL("""CREATE TABLE query_history(history_id INTEGER PRIMARY KEY AUTOINCREMENT,
                city_id TEXT REFERENCES cities(city_id) ON DELETE SET NULL, city_snapshot_json TEXT NOT NULL,
                queried_at INTEGER NOT NULL, temperature_c REAL, source TEXT NOT NULL)""")
            db.execSQL("CREATE INDEX idx_history_time ON query_history(queried_at DESC)")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            error("Unsupported database migration $oldVersion -> $newVersion")
        }
    }
    private suspend fun <T> access(block: (SQLiteDatabase) -> T): AppResult<T> = withContext(Dispatchers.IO) {
        try { lock.withLock { AppResult.Success(block(helper.writableDatabase)) } }
        catch (e: android.database.sqlite.SQLiteConstraintException) {
            AppResult.Failure(if(e.message?.contains("UNIQUE constraint failed: cities") == true)AppError.Duplicate else AppError.Storage)
        }
        catch (e: android.database.SQLException) { AppResult.Failure(AppError.Storage, "数据库读写失败") }
        catch (e: org.json.JSONException) { AppResult.Failure(AppError.InvalidPayload, "缓存数据不合法，请重新获取天气") }
    }
    // 一组写操作放在事务中；成功后更新 changes，通知订阅城市列表的界面重新读取。
    private suspend fun write(block: (SQLiteDatabase) -> Unit): AppResult<Unit> = access { db ->
        db.beginTransaction()
        try { block(db); db.setTransactionSuccessful() } finally { db.endTransaction() }
    }.also { if (it is AppResult.Success) changes.update { old -> old + 1 } }
    override suspend fun deleteCity(cityId: String): AppResult<Unit> = write { db ->
        db.delete("cities", "city_id=?", arrayOf(cityId))
        db.execSQL("""UPDATE user_settings SET current_city_id=(SELECT city_id FROM cities
            ORDER BY sort_order,created_at,city_id LIMIT 1) WHERE current_city_id IS NULL""")
    }
    override suspend fun setCurrentCity(cityId: String?): AppResult<Unit> = write { db ->
        db.execSQL("UPDATE user_settings SET current_city_id=? WHERE settings_id=1", arrayOf(cityId))
    }
    override suspend fun insertCity(city: CityRef, sortOrder: Int): AppResult<Unit> = access { db ->
        db.beginTransaction()
        try {
            val now = System.currentTimeMillis()
            db.insertOrThrow("cities", null, ContentValues().apply {
                put("city_id", city.id); put("provider", city.provider); put("provider_city_id", city.providerCityId)
                put("name", city.name); put("admin_area", city.adminArea); put("country_code", city.countryCode)
                put("latitude", city.latitude); put("longitude", city.longitude); put("timezone", city.timezone)
                put("sort_order", sortOrder); put("created_at", now); put("updated_at", now)
            })
            db.execSQL("UPDATE user_settings SET current_city_id=? WHERE current_city_id IS NULL", arrayOf(city.id))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }.also { if (it is AppResult.Success) changes.update { old -> old + 1 } }
    override suspend fun readCities(): AppResult<List<CityRef>> = access { db ->
        db.rawQuery("SELECT * FROM cities ORDER BY sort_order,created_at,city_id", null).use { c ->
            buildList {
                while (c.moveToNext()) {
                    fun text(key: String) = c.getString(c.getColumnIndexOrThrow(key))
                    add(CityRef(text("provider"),text("provider_city_id"),text("name"), text("admin_area"),
                        text("country_code"), c.getDouble(c.getColumnIndexOrThrow("latitude")),
                        c.getDouble(c.getColumnIndexOrThrow("longitude")),text("timezone")))
                }
            }
        }
    }
    override suspend fun readCurrentCityId(): AppResult<String?> = access { db ->
        db.rawQuery("SELECT current_city_id FROM user_settings WHERE settings_id=1", null).use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }
    // 将整份快照编码为 JSON 保存；按需同时记录本次查询，供离线查看和历史页面使用。
    override suspend fun saveSnapshot(snapshot:WeatherSnapshot, recordHistory:Boolean):AppResult<Unit> = write { db ->
        val payload=WeatherJson.encode(snapshot)
        val hourly=payload.remove("hourly").toString()
        val daily=payload.remove("daily").toString()
        for ((kind,json) in listOf("CURRENT" to payload.toString(),"HOURLY" to hourly,"DAILY" to daily)) {
            db.insertWithOnConflict("weather_cache",null,ContentValues().apply {
                put("city_id",snapshot.city.id);put("data_kind",kind);put("payload_json",json)
                put("schema_version",snapshot.schemaVersion);put("snapshot_id",snapshot.snapshotId)
                put("source",snapshot.source);put("observed_at",snapshot.current?.observedAt?:snapshot.fetchedAt)
                put("fetched_at",snapshot.fetchedAt);put("expires_at",if(kind=="CURRENT")snapshot.currentExpiresAt else snapshot.forecastExpiresAt)
            },SQLiteDatabase.CONFLICT_REPLACE).also { check(it != -1L) }
        }
        if(recordHistory) {
        db.delete("query_history","city_id=? AND queried_at>=? AND queried_at<=?",
            arrayOf(snapshot.city.id,(snapshot.fetchedAt-600_000L).toString(),snapshot.fetchedAt.toString()))
        db.insertOrThrow("query_history",null,ContentValues().apply {
            put("city_id",snapshot.city.id);put("city_snapshot_json",WeatherJson.city(snapshot.city).toString())
            put("queried_at",snapshot.fetchedAt);put("temperature_c",snapshot.current?.temperatureC);put("source",snapshot.source)
        })
        pruneHistory(db)
        }
    }
    // 读取缓存时检查归属城市和有效期；过旧数据不再作为当前天气返回。
    override suspend fun readCache(cityId:String,nowMillis:Long):AppResult<CachedWeather?> = access { db ->
        val parts=mutableMapOf<String,String>()
        db.rawQuery("SELECT data_kind,payload_json FROM weather_cache WHERE city_id=?",arrayOf(cityId)).use { c ->
            while(c.moveToNext()) parts[c.getString(0)]=c.getString(1)
        }
        if(parts.size!=3) null else {
            val json=JSONObject(parts.getValue("CURRENT"))
            json.put("hourly",org.json.JSONArray(parts.getValue("HOURLY")))
            json.put("daily",org.json.JSONArray(parts.getValue("DAILY")))
            val s=WeatherJson.decode(json)
            val age=nowMillis-s.fetchedAt
            when {
                age<0 || age>86_400_000L || s.schemaVersion!=WeatherSnapshot.SCHEMA_VERSION -> null
                else -> CachedWeather(s,age,if(nowMillis<=s.currentExpiresAt)Freshness.FRESH else Freshness.STALE)
            }
        }
    }
    override suspend fun readHistory(limit:Int):AppResult<List<QueryHistory>> = access { db ->
        pruneHistory(db)
        db.rawQuery("SELECT history_id,city_id,city_snapshot_json,queried_at,temperature_c,source FROM query_history ORDER BY queried_at DESC,history_id DESC LIMIT ?",
            arrayOf(limit.coerceIn(1,100).toString())).use { c -> buildList {
            while(c.moveToNext()) add(QueryHistory(c.getLong(0),c.getString(1),WeatherJson.city(JSONObject(c.getString(2))),
                c.getLong(3),if(c.isNull(4))null else c.getDouble(4),c.getString(5)))
        } }
    }
    private fun pruneHistory(db:SQLiteDatabase) {
        db.delete("query_history","queried_at<?",arrayOf((System.currentTimeMillis()-30L*86_400_000).toString()))
        db.execSQL("DELETE FROM query_history WHERE history_id NOT IN (SELECT history_id FROM query_history ORDER BY queried_at DESC,history_id DESC LIMIT 100)")
    }
    override suspend fun clear(scope:ClearScope):AppResult<Unit> = write { db ->
        db.delete(if(scope==ClearScope.CACHE)"weather_cache" else "query_history",null,null)
    }
    override suspend fun readPreferences():AppResult<UserPreferences> = access { db ->
        db.rawQuery("SELECT comfortable_min_c,comfortable_max_c,current_city_id FROM user_settings WHERE settings_id=1",null).use {
            check(it.moveToFirst());UserPreferences(it.getDouble(0),it.getDouble(1),it.getString(2))
        }
    }
    override suspend fun savePreferences(preferences:UserPreferences):AppResult<Unit> {
        val p=preferences
        if(!p.comfortableMinC.isFinite() || !p.comfortableMaxC.isFinite() ||
            p.comfortableMinC < -20 || p.comfortableMaxC > 45 || p.comfortableMinC >= p.comfortableMaxC)
            return AppResult.Failure(AppError.InvalidInput)
        return write { db -> db.execSQL("UPDATE user_settings SET comfortable_min_c=?,comfortable_max_c=?,updated_at=? WHERE settings_id=1",
            arrayOf(p.comfortableMinC,p.comfortableMaxC,System.currentTimeMillis())) }
    }
    override fun close() = helper.close()
}

// ========================================================================
// 3. 缓存数据的 JSON 编码与解码
// ========================================================================

/** Versioned database payload codec; no provider DTOs or AI content are stored here. */
internal object WeatherJson {
    fun city(c:CityRef)=JSONObject().apply {
        put("provider",c.provider); put("providerCityId",c.providerCityId); put("name",c.name)
        put("adminArea",c.adminArea);put("countryCode",c.countryCode)
        put("latitude",c.latitude);put("longitude",c.longitude);put("timezone",c.timezone)
    }
    fun city(j:JSONObject)=CityRef(j.getString("provider"),j.getString("providerCityId"),j.getString("name"),
        j.optionalText("adminArea"),j.optionalText("countryCode"),j.getDouble("latitude"),j.getDouble("longitude"),j.getString("timezone"))
    private fun JSONObject.optionalText(k:String)=if(isNull(k)) null else getString(k)
    private fun JSONObject.number(k:String)=if(isNull(k)) null else getDouble(k)
    private fun JSONObject.longOrNull(k:String)=if(isNull(k)) null else getLong(k)
    private fun <T> array(items:List<T>, encode:(T)->JSONObject)=JSONArray().apply { items.forEach{put(encode(it))} }
    private fun <T> JSONArray.list(decode:(JSONObject)->T)=(0 until length()).map{decode(getJSONObject(it))}
    fun encode(s:WeatherSnapshot)=JSONObject().apply {
        put("snapshotId",s.snapshotId);put("city",city(s.city));put("source",s.source)
        put("fetchedAt",s.fetchedAt);put("currentExpiresAt",s.currentExpiresAt)
        put("forecastExpiresAt",s.forecastExpiresAt);put("derived",s.derived);put("schemaVersion",s.schemaVersion)
        s.current?.let { c -> put("current",JSONObject().apply {
            put("temperatureC",c.temperatureC);put("feelsLikeC",c.feelsLikeC);put("humidityPercent",c.humidityPercent)
            put("windSpeedMps",c.windSpeedMps);put("pressureHpa",c.pressureHpa)
            put("conditionCode",c.conditionCode);put("conditionText",c.conditionText);put("isDay",c.isDay);put("observedAt",c.observedAt)
            put("visibilityMeters",c.visibilityMeters)
        }) }
        s.airQuality?.let { air -> put("airQuality",JSONObject().apply {
            put("observedAt",air.observedAt);put("usAqi",air.usAqi);put("pm25",air.pm25)
        }) }
        put("hourly",array(s.hourly){ h -> JSONObject().apply {
            put("timeMillis",h.timeMillis);put("temperatureC",h.temperatureC);put("conditionCode",h.conditionCode)
            put("precipitationProbabilityPercent",h.precipitationProbabilityPercent);put("windSpeedMps",h.windSpeedMps)
        } })
        put("daily",array(s.daily){ d -> JSONObject().apply {
            put("date",d.date);put("minC",d.minC);put("maxC",d.maxC)
            put("conditionCode",d.conditionCode);put("conditionText",d.conditionText)
            put("sunshineHours",d.sunshineHours);put("uvIndex",d.uvIndex)
            put("sunriseMillis",d.sunriseMillis);put("sunsetMillis",d.sunsetMillis)
        } })
        s.alignedHourly?.let { put("alignedHourly",array(it){ h -> JSONObject().put("timeMillis",h.timeMillis).put("temperature",h.temperature) }) }
    }
    fun decode(j:JSONObject):WeatherSnapshot {
        val current=j.optJSONObject("current")?.let { c -> CurrentConditions(c.number("temperatureC"),c.number("feelsLikeC"),
            c.number("humidityPercent"),c.number("windSpeedMps"),c.number("pressureHpa"),c.optionalText("conditionCode"),
            c.optionalText("conditionText"),if (c.isNull("isDay")) null else c.optBoolean("isDay"),c.getLong("observedAt"),c.number("visibilityMeters")) }
        return WeatherSnapshot(j.getString("snapshotId"),city(j.getJSONObject("city")),current,
            j.getJSONArray("hourly").list{h->HourlyDetail(h.getLong("timeMillis"),h.number("temperatureC"),h.optionalText("conditionCode"),
                h.number("precipitationProbabilityPercent"),h.number("windSpeedMps"))},
            j.getJSONArray("daily").list{d->DailyForecast(d.getString("date"),d.number("minC"),d.number("maxC"),d.optionalText("conditionCode"),d.optionalText("conditionText"),d.number("sunshineHours"),d.number("uvIndex"),d.longOrNull("sunriseMillis"),d.longOrNull("sunsetMillis"))},
            j.optJSONArray("alignedHourly")?.list{HourlyWeather(it.getLong("timeMillis"),it.getInt("temperature"))},
            j.getString("source"),j.getLong("fetchedAt"),j.getLong("currentExpiresAt"),j.getLong("forecastExpiresAt"),
            j.getBoolean("derived"),j.getInt("schemaVersion"),
            j.optJSONObject("airQuality")?.let{AirQuality(it.getLong("observedAt"),it.number("usAqi"),it.number("pm25"))})
    }
}

// ========================================================================
// 4. 本地存储接口
// ========================================================================

/**
 * ============================================================================
 * 队友接口：SQLite 本地存储（需求 6.4 API-014—016 / 023 / 025—027，FR-011—013）
 * ============================================================================
 * 责任人：SQLite 数据库模块（Room 或 SQLiteOpenHelper 均可）。
 *
 * 约定：
 * - 这是唯一允许被 City/Weather/Innovation 依赖的本地存储契约；其他模块不得直连 DAO。
 * - 表名与 SQL 由数据库负责人维护（weather_app.db / v1，cities、weather_cache、
 *   query_history、user_settings）。
 * - 所有写操作在事务内完成；失败返回 AppResult.Failure(AppError.Storage) 并回滚。
 * - 本接口只有 suspend（一次性 IO）与 Flow（订阅），不发任何网络请求。
 * - 实现类集中在本文件，在 ui/WeatherApp.kt 的 AppGraph.production() 中装配即可
 *   全量接管，UI 与 Repository 无需改动。
 *
 * 与需求编号的对应：
 *   observeCities            → API-010（替代内存列表持有）
 *   insertCity               → API-016
 *   deleteCity               → API-023
 *   setCurrentCity           → API-012 的持久化部分
 *   saveSnapshot             → API-014（写缓存 + 可选写查询历史，同一事务）
 *   readCache                → API-015（返回 age/freshness）
 *   readPreferences/save     → API-025
 *   readHistory              → API-026
 *   clear                    → API-027（只允许 CACHE / HISTORY）
 */
interface LocalStore {

    fun observeCities(): Flow<List<CityRef>>

    fun observeCurrentCityId(): Flow<String?>

    suspend fun readCities(): AppResult<List<CityRef>>

    suspend fun insertCity(city: CityRef, sortOrder: Int): AppResult<Unit>

    suspend fun deleteCity(cityId: String): AppResult<Unit>

    suspend fun setCurrentCity(cityId: String?): AppResult<Unit>

    suspend fun readCurrentCityId(): AppResult<String?>

    suspend fun saveSnapshot(snapshot: WeatherSnapshot, recordHistory: Boolean): AppResult<Unit>

    suspend fun readCache(cityId: String, nowMillis: Long): AppResult<CachedWeather?>

    suspend fun readPreferences(): AppResult<UserPreferences>

    suspend fun savePreferences(preferences: UserPreferences): AppResult<Unit>

    suspend fun readHistory(limit: Int = 100): AppResult<List<QueryHistory>>

    suspend fun clear(scope: ClearScope): AppResult<Unit>
}

// ========================================================================
// 5. 用于测试与默认装配的内存存储
// ========================================================================

/**
 * 默认内存实现：让「城市管理 / 天气查询 / 趋势」在数据库模块交付前即可完整跑通。
 *
 * 它**不是** SQLite 交付物：进程退出即丢数据，不满足 FR-011/012/013。
 * 数据库负责人实现 [LocalStore] 后，在 AppGraph 中替换本类即可，无需改动其它文件。
 */
class InMemoryLocalStore : LocalStore {

    private val lock = Mutex()
    private val citiesFlow = MutableStateFlow<List<CityRef>>(emptyList())
    private val currentCityFlow = MutableStateFlow<String?>(null)
    private val snapshotsFlow = MutableStateFlow<Map<String, WeatherSnapshot>>(emptyMap())
    private val historyFlow = MutableStateFlow<List<QueryHistory>>(emptyList())
    private val preferencesFlow = MutableStateFlow(UserPreferences())

    override fun observeCities(): Flow<List<CityRef>> = citiesFlow

    override fun observeCurrentCityId(): Flow<String?> = currentCityFlow

    override suspend fun readCities(): AppResult<List<CityRef>> = AppResult.Success(citiesFlow.value)

    override suspend fun insertCity(city: CityRef, sortOrder: Int): AppResult<Unit> = lock.withLock {
        val existing = citiesFlow.value
        if (existing.any { it.id == city.id }) {
            return@withLock AppResult.Failure(AppError.Duplicate, city.id)
        }
        citiesFlow.value = existing + city
        if (currentCityFlow.value == null) currentCityFlow.value = city.id
        AppResult.Success(Unit)
    }

    override suspend fun deleteCity(cityId: String): AppResult<Unit> = lock.withLock {
        val remaining = citiesFlow.value.filterNot { it.id == cityId }
        citiesFlow.value = remaining
        if (currentCityFlow.value == cityId || currentCityFlow.value !in remaining.map { it.id }) {
            currentCityFlow.value = remaining.firstOrNull()?.id
        }
        AppResult.Success(Unit)
    }

    override suspend fun setCurrentCity(cityId: String?): AppResult<Unit> {
        if (cityId != null && citiesFlow.value.none { it.id == cityId }) {
            return AppResult.Failure(AppError.InvalidCity, cityId)
        }
        currentCityFlow.value = cityId
        return AppResult.Success(Unit)
    }

    override suspend fun readCurrentCityId(): AppResult<String?> = AppResult.Success(currentCityFlow.value)

    override suspend fun saveSnapshot(snapshot: WeatherSnapshot, recordHistory: Boolean): AppResult<Unit> =
        lock.withLock {
            snapshotsFlow.value = snapshotsFlow.value + (snapshot.city.id to snapshot)
            if (recordHistory) {
                val entry = QueryHistory(
                    cityId = snapshot.city.id,
                    city = snapshot.city,
                    queriedAt = snapshot.fetchedAt,
                    temperatureC = snapshot.current?.temperatureC,
                    source = snapshot.source,
                )
                val cutoff = snapshot.fetchedAt - HISTORY_RETENTION_MILLIS
                historyFlow.value = (listOf(entry) + historyFlow.value)
                    .filter { it.queriedAt >= cutoff }
                    .take(HISTORY_LIMIT)
            }
            AppResult.Success(Unit)
        }

    override suspend fun readCache(cityId: String, nowMillis: Long): AppResult<CachedWeather?> {
        val snapshot = snapshotsFlow.value[cityId] ?: return AppResult.Success(null)
        val age = nowMillis - snapshot.fetchedAt
        if (age > OFFLINE_MAX_AGE_MILLIS) return AppResult.Success(null)
        val freshness = if (age <= WeatherSnapshot.CURRENT_TTL_MILLIS) Freshness.FRESH else Freshness.STALE
        return AppResult.Success(CachedWeather(snapshot, age, freshness))
    }

    override suspend fun readPreferences(): AppResult<UserPreferences> = AppResult.Success(preferencesFlow.value)

    override suspend fun savePreferences(preferences: UserPreferences): AppResult<Unit> {
        preferencesFlow.value = preferences
        return AppResult.Success(Unit)
    }

    override suspend fun readHistory(limit: Int): AppResult<List<QueryHistory>> =
        AppResult.Success(historyFlow.value.take(limit.coerceIn(1, HISTORY_LIMIT)))

    override suspend fun clear(scope: ClearScope): AppResult<Unit> = lock.withLock {
        when (scope) {
            ClearScope.CACHE -> snapshotsFlow.value = emptyMap()
            ClearScope.HISTORY -> historyFlow.value = emptyList()
        }
        AppResult.Success(Unit)
    }

    private companion object {
        const val HISTORY_LIMIT = 100
        const val HISTORY_RETENTION_MILLIS = 30L * 24 * 60 * 60 * 1000
        /** 超过 24h 的缓存不再作为「当前天气」展示（FR-012）。 */
        const val OFFLINE_MAX_AGE_MILLIS = 24L * 60 * 60 * 1000
    }
}
