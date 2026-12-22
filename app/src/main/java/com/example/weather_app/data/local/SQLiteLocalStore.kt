package com.example.weather_app.data.local

import android.content.Context
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.example.weather_app.core.AppResult
import com.example.weather_app.core.AppError
import com.example.weather_app.core.getOrThrow
import com.example.weather_app.model.CityRef
import com.example.weather_app.model.*
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.Closeable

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
