# 架构说明（基本功能部分）

责任人：基本功能模块（城市天气查询 / 城市管理系统 / 天气趋势展示）
对应需求：FR-001—FR-010，接口 API-001—013，数据模型见需求 7.3

## 分层与依赖方向

```
Compose UI (MainActivity.kt)
        │  只读 UiState、只发事件
        ▼
WeatherAppState (ui/WeatherAppState.kt)        状态机：requestId、切城、刷新节流
        │
        ▼
Repository（唯一业务入口）
 ├─ CityRepository      城市候选/判重/上限/当前城市
 ├─ WeatherRepository   请求合并/缓存降级/快照组装/25 点对齐
 └─ (队友) ImageRepository / AdviceRepository / TravelWindowEvaluator
        │
        ├──► Gateway（data/remote）真实天气与地理服务
        └──► LocalStore（data/local）本地存储接口
```

`AppGraph` 由 `ui/AppContainer.kt` 的进程级单例持有（`AppContainer.graph`），
这样屏幕旋转重建 Activity 时不会丢掉内存态的城市与缓存；进程被杀后的恢复仍由 `LocalStore` 负责。

规则：

- UI 不直接调网络或数据库；Repository 不返回 DTO 或数据库实体给 Compose。
- 公共契约只依赖基础 Kotlin 类型；错误统一用 `AppResult<T>` + `AppError`，不在 UI 层判断 HTTP 码。
- 旧契约 `WeatherDataSource`（API-001/002）保留签名，由 `RepositoryBackedWeatherDataSource` 实现，
  供旧调用方与演示页使用；真实服务失效只走缓存或返回分类错误，**不会**静默回退 Demo。

## 文件地图

| 目录 | 文件 | 职责 |
|---|---|---|
| `core/` | `AppResult.kt`、`AppError.kt` | 统一结果与错误枚举（需求 6.8） |
| `model/` | `CityRef.kt`、`WeatherModels.kt`、`EngagementModels.kt` | 规范数据模型（需求 7.3） |
| `legacy/` | `LegacyWeatherContract.kt` | 旧 `CityWeather`/`HourlyWeather`/`WeatherScreenData`/`WeatherDataSource`/`DemoWeatherDataSource` |
| `forecast/` | `HourlyAligner.kt`、`WeatherCodes.kt`、`WindScale.kt` | 25 点对齐、WMO 天气码映射、蒲福风级 |
| `data/remote/` | `HttpJsonClient.kt`、`WeatherGateway.kt`、`OpenMeteoGateway.kt` | 真实天气与地理服务接入 |
| `data/local/` | `LocalStore.kt`、`InMemoryLocalStore.kt` | 本地存储契约 + 临时内存实现（队友替换） |
| `data/repo/` | `CityRepository.kt`、`WeatherRepository.kt`、`LegacyMapper.kt`、`RepositoryBackedWeatherDataSource.kt` | 业务逻辑与兼容映射 |
| `data/repo/` | `ImageRepository.kt`、`AdviceRepository.kt` | 队友模块契约与占位实现 |
| `domain/` | `TravelWindowEvaluator.kt` | 创新项规则契约与占位实现 |
| `ui/` | `AppGraph.kt`、`WeatherAppState.kt`、`UiModels.kt` | 依赖装配、页面状态机、展示模型 |

## 关键实现要点

### 1. 城市查询（FR-001 / FR-002）

- 地理服务：`geocoding-api.open-meteo.com/v1/search`，`count≤20`、`language=zh`，空串不发请求。
- 候选以 `provider + providerCityId` 为身份，显示为「城市 · 行政区 · 国家码」，同名城市靠行政区区分。
- 天气：一次 `/v1/forecast` 取回 `current + hourly + daily`，`wind_speed_unit=ms`、`timeformat=unixtime`、
  气压取 `surface_pressure`（UI 标注「地面气压」）。
- 缺失指标保持 `null`，UI 显示「暂无」；旧模型的 Int 字段不塞哨兵值。

### 2. 刷新与并发（FR-003）

- `WeatherRepository` 用 `Mutex + CompletableDeferred` 做同城请求合并：并发刷新只有一次网络访问。
- `WeatherAppState` 用自增 `requestId` 提交结果：慢响应不会覆盖新选中的城市。
- 手动刷新间隔 <10s 直接拒绝；失败保留旧快照并提供重试；取消不提示错误。
- 缓存策略：当前 30min、预报 3h（`WeatherSnapshot.CURRENT_TTL_MILLIS/FORECAST_TTL_MILLIS`），
  过期但 ≤24h 标记 `STALE` 后仍可展示，超过 24h 视为无缓存。

### 3. 城市管理（FR-004—FR-007）

- 添加：按 `provider + providerCityId` 判重，返回 `Added / AlreadyExists`，最多 20 个；
- 删除：删除当前城后自动选排序首项，删光后回到空态；未知 id 幂等成功；
- 恢复：`resolveStartupCity()` 校验上次城市是否仍存在，失效回落首项；
- 切换：`WeatherAppState` 先清空旧城视图再加载，杜绝异城数据串台。

### 4. 天气趋势（FR-008—FR-010）

- `HourlyAligner` 生成严格 25 点：t0 = 当前观测时间，第 0 点用真实当前温度，
  i=1..24 目标 = t0+i×1h；有精确样本直接用，否则仅在左右完整样本间线性插值，
  不外推、不补零、不复用末值；覆盖不足返回 `CoverageMissing`。
- 插值存在时 `derived=true`，UI 明示「温度曲线按小时对齐估算」。
- 天气状态、降水概率、风速不插值，取目标时刻最近的原生小时记录（≤30min 容差）。
- 时段 `HourRange`：`ALL / NEXT_6H / H6_TO_12 / H12_TO_24`，只在快照内部切片，不重新联网，
  不修改底层 25 点；时间按城市时区格式化（`ForecastViewData.timezone`）。
- 趋势页的数据**只来自** `WeatherRepository.forecastView(snapshot, range)`（`state.forecast(range)`），
  页面自己不再重算离群/覆盖判定，避免出现两套「是否可用」的口径。
- 多日预报按城市本地日期升序，标题按实际天数显示（Open-Meteo 的 daily 含今天，故「未来 N 天」= 长度 − 1）。

### 5. 错误映射

`HttpJsonClient.mapHttpError`：400/422→InvalidInput，401/403→Auth，404→NotFound，
408/504→Timeout，429→RateLimited，5xx→Network；IO/DNS→Network，超时→Timeout，
JSON 结构异常→InvalidPayload。UI 只展示 `AppError.defaultMessage` + 可选 detail。

## 编译与运行

- 本部分未新增任何 Gradle 依赖：HTTP 用 `HttpURLConnection`，JSON 用 Android 自带 `org.json`，
  协程来自 Compose 运行时的传递依赖，因此 AGP 9.3.3 / Kotlin 2.2.10 / Compose BOM 2026.02.01 无需改动。
- 需要新增权限：`android.permission.INTERNET`（已加入 `AndroidManifest.xml`）。
- 构建：`.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest`
- 单元测试：`HourlyAlignerTest`（25 点/跨午夜/覆盖不足/风级/天气码/区间）、`CityRepositoryTest`（判重/上限/删除后选择）。
