# 对接说明（操作手册）

> 历史交付记录：旧天气接口及演示数据已在后续源码清理中移除；当前文件位置和功能入口见 [功能代码导航与答辩说明](../功能代码导航与答辩说明.md)。

面向：数据库 / 服务器与图片共享 / 大模型建议 / 创新功能 四位同学。
目标：你们各自交付后，只在 **`ui/AppGraph.kt` 换一行**，页面与业务逻辑不需要改动。

---

## 0. 先记住三条硬规则

1. **界面不碰数据层**：`MainActivity.kt` 只读 `WeatherAppState` 暴露的 UiState，只发事件。
2. **错误只走一个枚举**：`core/AppError`，Repository 返回 `AppResult.Failure(error, detail)`；
   新增错误必须先加枚举值，再在 PR 说明里写清调用方如何展示。
3. **不伪造数据**：缺指标返回 `null` 让 UI 显示「暂无」；不许回退 `DemoWeatherDataSource`，不许用 0 占位。

---

## 1. 目录分工

```
app/src/main/java/com/example/weather_app/
├── core/          公共：AppResult、AppError                ← 公共契约负责人维护
├── model/         公共：CityRef、WeatherSnapshot、DaySummary… ← 公共契约负责人维护
├── legacy/        旧契约（签名冻结）                        ← 谁都不改签名
├── forecast/      25 点对齐、天气码、风级                    ← 基本功能（我）
├── data/remote/   Open-Meteo 网关、HTTP 客户端               ← 基本功能（我）
├── data/local/    LocalStore 契约（实现归数据库同学）
├── data/repo/     City/Weather Repository（我）；Image/Advice（你们实现）
├── domain/        TravelWindowEvaluator 契约（创新同学实现）
└── ui/            AppGraph 装配点、WeatherAppState、页面模型
```

你们**新增**的文件放这里：

| 同学 | 新增文件建议 | 不要改 |
|---|---|---|
| 数据库 | `data/local/RoomLocalStore.kt`、`data/local/entity/*`、`data/local/dao/*` | `LocalStore.kt` 的签名（如需扩展先提 PR 讨论） |
| 图片 | `data/repo/HttpImageRepository.kt`、`data/remote/ImageApi.kt` | 天气/城市相关文件 |
| AI 建议 | `data/repo/BackendAdviceRepository.kt`、`data/remote/AdviceApi.kt` | `RuleBasedAdviceRepository.kt`（保留作降级） |
| 创新 | `domain/TravelWindowRules.kt`、`ui/TrendScreen` 之外的新页面 | 25 点对齐与 `HourRange` 语义 |

---

## 2. 四个接缝：签名与替换步骤

### 2.1 数据库 → `LocalStore`

```kotlin
// data/local/LocalStore.kt（已存在，签名不要改）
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
```

行为要求（`InMemoryLocalStore` 是参考实现，可对照）：

| 方法 | 必须保证 |
|---|---|
| `insertCity` | 按 `CityRef.id` 判重，冲突返回 `Duplicate`；城市与当前选择同一事务 |
| `deleteCity` | 删除后当前选择失效则自动指向剩余首项；删光置 `null`；失败回滚返回 `Storage` |
| `saveSnapshot` | 缓存与历史同一事务；`recordHistory=false` 时不动历史；历史 100 条 / 30 天 |
| `readCache` | `age ≤ 30min → FRESH`、`≤ 24h → STALE`、`> 24h → null`；`ageMillis` 用 `now - fetchedAt` |
| `clear` | 只允许 `CACHE`/`HISTORY`，**不允许删城市** |
| Flow | `observeCities/observeCurrentCityId` 变化即发射，供 UI 与启动恢复使用 |

> 线程提示：城市列表变化时 `WeatherAppState.refreshSummaries` 会对每个城市调一次 `readCache`，
> 这些调用发生在主线程协程里。Room 实现请自己在方法内 `withContext(Dispatchers.IO)`，
> 或在 DAO 上用挂起查询，别让磁盘 IO 留在主线程。

接入方式：

```kotlin
// ui/AppGraph.kt
class AppGraph(
    val localStore: LocalStore = InMemoryLocalStore(),   // ← 改成 RoomLocalStore(context)
    …
)
// ui/AppContainer.kt
object AppContainer {
    lateinit var appContext: Context                     // 在 MainActivity.onCreate 里赋值一次
    val graph: AppGraph by lazy { AppGraph(localStore = RoomLocalStore(appContext)) }
}
```

自测：`CityRepositoryTest` 全部通过（换成 Room 实现后应仍然绿）；杀进程重开城市与当前城仍在；
飞行模式下能恢复城市列表，天气显示「缓存数据」标签。

### 2.2 图片共享 → `ImageRepository`

```kotlin
interface ImageRepository {
    suspend fun uploadImage(city: CityRef, image: UploadImage, idempotencyKey: String): AppResult<ImageResource>
    suspend fun listImages(cityId: String, cursor: String? = null, limit: Int = 20): AppResult<ImagePage>
    suspend fun getImageDetail(imageId: String): AppResult<ImageResource>
}
```

- 按需求 6.5 的 HTTP 契约实现（`POST /api/v1/images` 是 multipart，不是纯 JSON；上传带 `Idempotency-Key`）。
- 只消费 `CityRef`，不碰天气；`401→Auth`、`413→Unavailable`（提示「图片过大」）、`429→RateLimited`。
- 页面需要图片库时（Coil 等）把版本一起写进 PR，先确认与 Compose BOM 2026.02.01 兼容。

接入：`AppGraph(imageRepository = HttpImageRepository(sessionToken = …))`。

自测：同城列表分页能翻页、重复上传同一幂等键不产生两条、超时重试不重复入库。

### 2.3 大模型建议 → `AdviceRepository`

```kotlin
interface AdviceRepository {
    suspend fun getAdvice(input: AdviceInput): AppResult<AdviceBundle>
    suspend fun getClothingAdvice(input: AdviceInput): AppResult<AdviceItem>
    suspend fun getTravelAdvice(input: AdviceInput): AppResult<AdviceItem>
}
```

- 输入只读 `AdviceInput`（天气白名单 + `scene`），不新增天气事实、不冒充预警。
- 同 `snapshotId` 30 分钟内复用；失败返回 `source = RULE`（可直接组合 `RuleBasedAdviceRepository` 作 fallback）。
- 每类 ≤120 字、总 ≤600 字，超限按 `InvalidPayload`。

接入：`AppGraph(adviceRepository = BackendAdviceRepository(fallback = RuleBasedAdviceRepository()))`。

自测：断网时界面显示「规则提示」而不是「AI 生成」；同一快照连续打开不重复请求。

### 2.4 创新功能 → `TravelWindowEvaluator`

```kotlin
interface TravelWindowEvaluator {
    val ruleVersion: String            // 服务端邮件通知复用同一版本号
    fun evaluate(hours: List<HourlyDetail>, preferences: UserPreferences, nowMillis: Long): AppResult<List<TravelWindow>>
}
```

- 输入是**原生小时**（不是对齐后的 25 点）；输出区间 `[start, end)`、至少 2 小时。
- 指标缺失的时段不得推荐；偏好从 `LocalStore.readPreferences()` 取（默认 15/28℃）。

接入：`AppGraph(travelWindowEvaluator = TravelWindowRules())`。

自测：夜间/降水时段被排除；跨午夜窗口边界正确；`ruleVersion` 改动写进 PR。

---

## 3. 你可以直接用的现成资产

| 资产 | 位置 | 用途 |
|---|---|---|
| `AppResult` / `AppError` | `core/` | 统一返回值与错误分类 |
| `CityRef` | `model/CityRef.kt` | 城市身份 `provider:providerCityId`、显示标签、坐标合法性 |
| `WeatherSnapshot` | `model/WeatherModels.kt` | 天气事实快照（含 TTL、`snapshotId`、`derived`）；AI/创新模块只消费它 |
| `ForecastViewData` / `HourRange` | `model/WeatherModels.kt` | 区间切片结果，趋势页唯一数据源 |
| `HourlyAligner` | `forecast/HourlyAligner.kt` | 25 点对齐；`pointsOfRange()` 供分段 |
| `HttpJsonClient` | `data/remote/HttpJsonClient.kt` | 现成的 GET+JSON 客户端与错误映射（若你们的服务是 POST/JSON，可在同类里加 `postJson`） |
| `InMemoryLocalStore` | `data/local/InMemoryLocalStore.kt` | 参考实现，行为对齐它再替换 |
| 单元测试 | `app/src/test/…/HourlyAlignerTest.kt`、`CityRepositoryTest.kt` | 改接口后先跑这两个，保证没破坏基本功能 |

---

## 4. 建议的开发顺序

1. **数据库**（最先）：其余三个模块都要读写缓存/偏好，它先落地，别人才能联调持久化。
2. **图片**：独立于天气，可并行；依赖会话令牌，先跟维护者要演示令牌。
3. **AI 建议**：依赖后端代理可用；先用 `RuleBasedAdviceRepository` 占住 UI。
4. **创新 + 邮件**：规则依赖 `HourlyDetail` 与偏好，最后接；邮件调度在服务端，与 App 解耦。

联调检查点：

- [ ] 打开 App 首页能看到真实天气与来源时间
- [ ] 城市页搜索「杭州」出现候选，添加后可切换，重复添加有提示
- [ ] 杀进程重开，城市与当前选择恢复（DB 到位后）
- [ ] 断网重开显示缓存 + 「缓存数据」标记，不显示 Demo
- [ ] 趋势页三段切换，时间与城市时区一致
- [ ] 你们各自的页面在关掉开关/断网时有明确错误态，不白屏

---

## 5. 变更流程（团队约定）

1. 从最新 `main` 拉分支：`feature/<模块>-<简述>`。
2. 只 `git add` 自己的文件，不提交 `local.properties`、构建产物、密钥。
3. PR 描述写清：影响的接口编号、是否改签名、兼容方式、迁移步骤、验证方式（跑了哪些测试/手工步骤）。
4. 改公共契约（`core/`、`model/`）必须单独提 PR，并 @ 另外两人确认。
5. 合并前保证 `:app:testDebugUnitTest` 通过。

PR 模板：

```markdown
## 模块
- 接口：API-0xx
## 变更
- 新增/修改了哪些文件
- 是否改动公共契约（是/否 + 原因）
## 兼容
- 旧契约（WeatherDataSource / HourlyWeather）是否受影响
## 验证
- [ ] :app:testDebugUnitTest
- [ ] 真机步骤 1/2/3
## 风险与回滚
```

---

## 6. 常见坑

1. 不要在 Composable 里直接 `launch { repository… }` 改 UI 状态——统一走 `WeatherAppState`。
2. 不要用设备时区格式化跨城时间，统一用 `snapshot.city.timezone` / `ForecastViewData.timezone`。
3. 不要把「温度曲线」当真值：插值点带 `derived=true`，界面必须保留「按小时对齐估算」提示。
4. 不要往 `WeatherScreenData` 的 Int 字段塞 `-1/0` 表示缺失——缺项就是 `null`。
5. 图片/邮箱/模型密钥一律不进 APK，也不进 Git；演示会话令牌由维护者分发。
