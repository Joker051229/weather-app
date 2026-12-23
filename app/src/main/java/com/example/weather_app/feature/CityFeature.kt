package com.example.weather_app.feature

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.weather_app.R
import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import com.example.weather_app.core.valueOrNull
import com.example.weather_app.model.CityRef
import com.example.weather_app.ui.common.Ink
import com.example.weather_app.ui.common.Muted
import com.example.weather_app.ui.common.Sky
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 城市管理：本功能的页面、处理和数据实现集中在本文件。
 * 讲解顺序：CityScreen() → WeatherAppState 的回调 → CityRepository → LocalStore。
 * 公共数据结构在 model/，页面切换在 ui/WeatherApp.kt；服务端仍独立运行。
 */

// ========================================================================
// 1. 城市管理页面与搜索、添加、删除、选择事件
// ========================================================================

/**
 * 城市管理：搜索城市、添加关注、切换当前城市和删除城市。
 * 页面读取 CityUiState；查询与数据库操作由 WeatherAppState 转交 CityRepository。
 * 底部的插画与分区标题仅服务于本页面，因此作为私有组件保留在此文件。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CityScreen(
    cityUi: CityUiState,
    onQueryChange: (String) -> Unit,
    onAdd: (CityRef) -> Unit,
    onSelect: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 城市列表、搜索候选项和消息统一来自 CityUiState，页面通过回调发起增删切换操作。
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("城市管理", color = Ink, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                    Text("添加常用城市，快速切换天气", color = Muted, fontSize = 12.sp)
                }
                CityManagementIllustration(Modifier.size(width = 78.dp, height = 56.dp))
            }
            OutlinedTextField(
                value = cityUi.query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                label = { Text("搜索城市") },
                placeholder = { Text("输入城市或省份，例如 长沙、湖南") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null, tint = Muted) },
                trailingIcon = if (cityUi.query.isNotBlank()) ({
                    TextButton(onClick = { onQueryChange("") }) { Text("清除", color = Muted) }
                }) else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
            cityUi.message?.let { message ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(message, color = Sky, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClearMessage) { Text("知道了", color = Muted, fontSize = 12.sp) }
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        if (cityUi.query.isNotBlank()) {
            item {
                CitySectionTitle(
                    title = if (cityUi.searchError != null) "搜索失败" else "搜索结果",
                    trailing = if (cityUi.searching) "搜索中…" else cityUi.candidates.size.takeIf { it > 0 }?.let { "$it 个" },
                    error = cityUi.searchError != null,
                )
                cityUi.searchError?.let { Text(it, color = Color(0xFFC1502E), fontSize = 12.sp) }
                if (!cityUi.searching && cityUi.searchError == null && cityUi.candidates.isEmpty()) {
                    Text("没有匹配城市，换个关键词试试", color = Muted, fontSize = 13.sp)
                }
            }
            items(cityUi.candidates, key = { it.id }) { candidate ->
                val saved = candidate.id in cityUi.savedIds
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(Color.White).border(1.dp, Color(0xFFE9EEF6), RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(candidate.displayLabel, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    }
                    TextButton(onClick = { if (!saved) onAdd(candidate) }, enabled = !saved) {
                        Text(if (saved) "已添加" else "添加并查看", color = if (saved) Muted else Sky)
                    }
                }
            }
            item { Spacer(Modifier.height(18.dp)) }
        }

        item {
            CitySectionTitle("我的城市", "${cityUi.cities.size}/${CityRepository.MAX_CITIES}")
        }

        items(cityUi.cities, key = { it.id }) { city ->
            val isCurrent = city.id == cityUi.currentId
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(if (isCurrent) Color(0xFFF7FAFF) else Color.White)
                    .border(1.dp, if (isCurrent) Color(0xFFD9E5FF) else Color(0xFFE9EEF6), RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clickable { onSelect(city.id) }, verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(if (isCurrent) Color(0xFFEAF0FF) else Color(0xFFF1F4F8)), contentAlignment = Alignment.Center) {
                            Icon(painterResource(R.drawable.ic_cities), contentDescription = null, tint = if (isCurrent) Sky else Muted)
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(city.displayLabel, color = Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                if (isCurrent) {
                                    Text("当前", color = Sky, fontSize = 11.sp,
                                        modifier = Modifier.background(Color(0xFFEAF0FF), RoundedCornerShape(50))
                                            .padding(horizontal = 8.dp, vertical = 4.dp))
                                }
                            }
                            Text(cityUi.summaries[city.id] ?: "天气尚未加载", color = Muted, fontSize = 12.sp)
                        }
                    }
                TextButton(onClick = { onRemove(city.id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("删除", color = Muted) }
                }
            }
        }

        if (cityUi.cities.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(20.dp)) {
                    Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        CityManagementIllustration(Modifier.size(width = 76.dp, height = 54.dp))
                        Text("还没有城市，搜索后添加即可查看天气", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(start = 14.dp))
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun CitySectionTitle(title: String, trailing: String? = null, error: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = if (error) Color(0xFFC1502E) else Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        trailing?.let { Text(it, color = Muted, fontSize = 12.sp) }
    }
}

@Composable
private fun CityManagementIllustration(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawCircle(Color(0xFFFFD987), radius = h * .15f, center = androidx.compose.ui.geometry.Offset(w * .73f, h * .25f))
        drawCircle(Color(0xFFBBD8F7), radius = h * .21f, center = androidx.compose.ui.geometry.Offset(w * .40f, h * .38f))
        drawCircle(Color(0xFFBBD8F7), radius = h * .25f, center = androidx.compose.ui.geometry.Offset(w * .57f, h * .33f))
        drawCircle(Color(0xFFBBD8F7), radius = h * .18f, center = androidx.compose.ui.geometry.Offset(w * .73f, h * .40f))
        val baseline = h * .92f
        val buildings = listOf(
            Triple(.08f, .38f, Color(0xFF9CBCE8)),
            Triple(.29f, .54f, Color(0xFF83A8DB)),
            Triple(.55f, .43f, Color(0xFFA9C4E8)),
            Triple(.77f, .31f, Color(0xFF91B3E0)),
        )
        buildings.forEachIndexed { index, (x, height, color) ->
            val left = w * x
            val buildingWidth = w * if (index == 1) .20f else .17f
            val top = baseline - h * height
            drawRoundRect(color, androidx.compose.ui.geometry.Offset(left, top),
                androidx.compose.ui.geometry.Size(buildingWidth, baseline - top),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
            repeat(2) { row ->
                drawCircle(Color.White.copy(alpha = .78f), radius = 1.2.dp.toPx(),
                    center = androidx.compose.ui.geometry.Offset(left + buildingWidth * .35f, top + h * (.12f + row * .13f)))
                drawCircle(Color.White.copy(alpha = .78f), radius = 1.2.dp.toPx(),
                    center = androidx.compose.ui.geometry.Offset(left + buildingWidth * .68f, top + h * (.12f + row * .13f)))
            }
        }
    }
}

// ========================================================================
// 2. 城市页面状态
// ========================================================================

/** 城市管理页面状态：关注列表、当前城市、搜索候选项、加载标记和操作消息。 */
data class CityUiState(
    val cities: List<com.example.weather_app.model.CityRef> = emptyList(),
    val currentId: String? = null,
    val query: String = "",
    val candidates: List<com.example.weather_app.model.CityRef> = emptyList(),
    val searching: Boolean = false,
    val searchError: String? = null,
    val message: String? = null,
    val savedIds: Set<String> = emptySet(),
    /** cityId → 缓存摘要（温度 · 状态 · 更新时间），无缓存则不含该键。 */
    val summaries: Map<String, String> = emptyMap(),
)

// ========================================================================
// 3. 城市搜索、判重、持久化和当前城市选择
// ========================================================================

enum class AddCityResult { Added, AlreadyExists }

sealed interface CurrentCityState {
    data object Loading : CurrentCityState
    data class Selected(val city: CityRef) : CurrentCityState
    data object Empty : CurrentCityState
    data class Failed(val error: AppError) : CurrentCityState
}

data class CityListState(
    val cities: List<CityRef> = emptyList(),
    val loading: Boolean = false,
    val error: AppError? = null,
)

/**
 * 城市管理（API-004 / 009—013，FR-001 / 004—007）。
 *
 * 负责：候选搜索、按 provider+providerCityId 判重、20 个上限、删除后选择一致性、
 * 当前城市持久化。不自己发天气请求，也不直连 DAO（只经 [LocalStore]）。
 */
class CityRepository(
    private val store: LocalStore,
    private val searchGateway: CitySearchGateway,
) {

    private val writeLock = Mutex()

    fun observeCities(): Flow<CityListState> = store.observeCities().map { CityListState(cities = it) }

    fun observeCurrentCity(): Flow<CurrentCityState> =
        combine(store.observeCities(), store.observeCurrentCityId()) { cities, currentId ->
            when {
                cities.isEmpty() -> CurrentCityState.Empty
                else -> {
                    val selected = cities.firstOrNull { it.id == currentId } ?: cities.first()
                    CurrentCityState.Selected(selected)
                }
            }
        }

    /** 城市搜索只返回候选项；点击添加后才写入关注列表。 */
    suspend fun searchCities(keyword: String): AppResult<List<CityRef>> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return AppResult.Success(emptyList())
        return when (val result = searchGateway.searchCityRefs(trimmed, MAX_CANDIDATES)) {
            is AppResult.Success -> AppResult.Success(
                result.value.distinctBy { it.id }.take(MAX_CANDIDATES),
            )
            is AppResult.Failure -> result
        }
    }

    /** 串行处理添加：验证城市、检查重复和数量上限，再保存到本地数据库。 */
    suspend fun addCity(city: CityRef): AppResult<AddCityResult> = writeLock.withLock {
        if (!city.isValid()) return@withLock AppResult.Failure(AppError.InvalidCity, city.id)
        val cities = store.readCities().valueOrNull().orEmpty()
        if (cities.any { it.id == city.id }) {
            return@withLock AppResult.Success(AddCityResult.AlreadyExists)
        }
        if (cities.size >= MAX_CITIES) {
            return@withLock AppResult.Failure(AppError.LimitReached, "最多 $MAX_CITIES 个城市")
        }
        when (store.insertCity(city, sortOrder = cities.size)) {
            is AppResult.Failure -> AppResult.Failure(AppError.Storage, "城市写入失败")
            is AppResult.Success -> AppResult.Success(AddCityResult.Added)
        }
    }

    /** 删除关注城市；当前城市的后续选择由本地存储和订阅状态协调。 */
    suspend fun removeCity(cityId: String): AppResult<Unit> = writeLock.withLock {
        val cities = store.readCities().valueOrNull().orEmpty()
        if (cities.none { it.id == cityId }) return@withLock AppResult.Success(Unit)
        store.deleteCity(cityId)
    }

    /** 保存当前城市 id；订阅者收到变化后重新加载该城市天气。 */
    suspend fun selectCity(cityId: String): AppResult<Unit> = writeLock.withLock {
        val cities = store.readCities().valueOrNull().orEmpty()
        if (cities.none { it.id == cityId }) {
            return@withLock AppResult.Failure(AppError.InvalidCity, cityId)
        }
        store.setCurrentCity(cityId)
    }

    /** FR-007：冷启动时若上次城市已失效，回落到排序首项；库为空返回 null。 */
    suspend fun resolveStartupCity(): AppResult<CityRef?> {
        val cities = store.readCities().valueOrNull().orEmpty()
        if (cities.isEmpty()) return AppResult.Success(null)
        val currentId = store.readCurrentCityId().valueOrNull()
        val selected = cities.firstOrNull { it.id == currentId } ?: cities.first()
        if (selected.id != currentId) store.setCurrentCity(selected.id)
        return AppResult.Success(selected)
    }

    companion object {
        const val MAX_CITIES = 20
        const val MAX_CANDIDATES = 32
    }
}

// ========================================================================
// 4. 本地省市目录搜索
// ========================================================================

/** GeoNames city IDs and coordinates for prefecture seats in mainland provincial regions. */
internal object ChinaCityDirectory {
    private data class Entry(val city: CityRef, val names: Set<String>)
    private data class Province(
        val shortName: String,
        val names: Set<String>,
        val cities: List<Entry>,
    )

    data class Search(
        val province: String,
        val place: String,
        val cities: List<CityRef>,
        val exactCityElsewhere: Boolean,
        private val aliases: Set<String>,
    ) {
        fun contains(admin1: String, countryCode: String?): Boolean =
            countryCode == "CN" && normalize(admin1) in aliases
    }

    private val provinces: List<Province> by lazy {
        val resource = checkNotNull(javaClass.getResourceAsStream("/china-prefectures.tsv"))
        resource.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.filter { it.isNotBlank() && !it.startsWith('#') }
                .map { it.split('\t') }
                .groupBy { it[0] }
                .values.map { rows ->
                    val first = rows.first()
                    val shortName = first[2]
                    val aliases = names(first[1], shortName, first[3])
                    val entries = rows.map { row ->
                        val city = CityRef(
                            provider = OpenMeteoGateway.PROVIDER,
                            providerCityId = row[4],
                            name = row[5],
                            adminArea = shortName.takeUnless { it == row[5].removeSuffix("市") },
                            countryCode = "CN",
                            latitude = row[7].toDouble(),
                            longitude = row[8].toDouble(),
                            timezone = "Asia/Shanghai",
                        )
                        Entry(city, names(city.name, city.name.removeSuffix("市"), row[6]))
                    }
                    Province(shortName, aliases, entries)
                }
        }
    }

    private val provinceByAlias by lazy {
        provinces.flatMap { province -> province.names.map { it to province } }.toMap()
    }

    private val chinesePrefixes by lazy {
        provinceByAlias.keys.filter { it.all { char -> Character.UnicodeScript.of(char.code) == Character.UnicodeScript.HAN } }
            .sortedByDescending { it.length }
    }

    fun parse(query: String): Search? {
        val input = Normalizer.normalize(query, Normalizer.Form.NFKC).trim()
        val compact = normalize(input)
        provinceByAlias[compact]?.let { return result(it, "") }

        val parts = input.split(',', limit = 2).map { it.trim() }
        if (parts.size == 2) {
            provinceByAlias[normalize(parts[0])]?.let { return result(it, parts[1]) }
            provinceByAlias[normalize(parts[1])]?.let { return result(it, parts[0]) }
            return null
        }

        for (prefix in chinesePrefixes) {
            if (!compact.startsWith(prefix) || compact.length == prefix.length) continue
            val place = compact.removePrefix(prefix)
            val province = provinceByAlias.getValue(prefix)
            val explicitlyQualified = prefix != normalize(province.shortName)
            if (explicitlyQualified || provinces.any { it.hasExactCity(place) }) {
                return result(province, place, rejectCrossProvinceCity = true)
            }
        }
        return null
    }

    private fun result(province: Province, place: String, rejectCrossProvinceCity: Boolean = false): Search {
        val key = normalize(place)
        val matches = when {
            key.isEmpty() -> province.cities
            province.hasExactCity(key) -> province.cities.filter { key in it.names }
            else -> province.cities.filter { entry -> entry.names.any { it.startsWith(key) } }
        }
        return Search(
            province = province.shortName,
            place = place,
            cities = matches.map { it.city },
            exactCityElsewhere = rejectCrossProvinceCity && key.isNotEmpty() && matches.isEmpty() &&
                provinces.any { it != province && it.hasExactCity(key) },
            aliases = province.names,
        )
    }

    private fun Province.hasExactCity(name: String): Boolean = cities.any { name in it.names }

    private fun names(vararg values: String) =
        values.flatMap { it.split('|') }.map(::normalize).filter { it.isNotEmpty() }.toSet()

    private fun normalize(value: String) =
        Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
            .filterNot { it.isWhitespace() || it == '·' }
}
