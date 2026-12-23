# 模块对接说明（给另外两位同学）

> 历史交付记录：旧天气接口及演示数据已在后续源码清理中移除；当前文件位置和功能入口见 [功能代码导航与答辩说明](../功能代码导航与答辩说明.md)。

本文件是「基本功能」部分交付时留给其余模块的接缝清单。所有接缝都已在代码里存在接口，
默认实现可让 App 现在就跑起来；你们只需提供实现类，并在 `ui/AppGraph.kt` 里换一行。

## 0. 一句话总览

| 模块 | 负责人 | 你们要实现的接口 | 替换位置 |
|---|---|---|---|
| SQLite 本地存储 | 数据库同学 | `LocalStore`（`data/local/LocalStore.kt`） | `AppGraph(localStore = …)` |
| 服务器与实景图片共享 | 服务器同学 | `ImageRepository`（`data/repo/ImageRepository.kt`） | `AppGraph(imageRepository = …)` |
| 大模型智能生活建议 | 任一同学（后端+客户端） | `AdviceRepository`（`data/repo/AdviceRepository.kt`） | `AppGraph(adviceRepository = …)` |
| 创新功能：出行天气窗口 | 创新功能同学 | `TravelWindowEvaluator`（`domain/TravelWindowEvaluator.kt`） | `AppGraph(travelWindowEvaluator = …)` |

```kotlin
// ui/AppGraph.kt 里唯一需要改的地方
class AppGraph(
    val localStore: LocalStore = InMemoryLocalStore(),              // ← 换成 RoomLocalStore(context)
    val imageRepository: ImageRepository = UnconfiguredImageRepository(), // ← 换成 HttpImageRepository(...)
    val adviceRepository: AdviceRepository = RuleBasedAdviceRepository(), // ← 换成 BackendAdviceRepository(...)
    val travelWindowEvaluator: TravelWindowEvaluator = UnavailableTravelWindowEvaluator(), // ← 换成规则实现
)
```

UI、Repository、状态机都只依赖接口，替换后**不需要修改任何页面代码**。

---

## 1. 数据库同学：`LocalStore`

对应需求：FR-011—FR-013，API-014/015/016/023/025/026/027，表结构见 7.4。

契约要点：

- 城市与「当前选择」必须**同一事务**写入；删除城市时同步修正当前选择（`deleteCity` 内部处理）。
- `saveSnapshot(snapshot, recordHistory)` 一次事务写缓存 + 可选写历史；失败整笔回滚并返回 `Storage`。
- `readCache(cityId, nowMillis)` 返回 `CachedWeather(snapshot, ageMillis, freshness)`：
  `age ≤ 30min` → `FRESH`；`≤ 24h` → `STALE`；`> 24h` → 返回 `null`（不当作当前天气）。
- 历史：只记成功查询，同城 10 分钟内合并，保留最近 100 条 / 30 天；`clear(CACHE)` 不删城市。
- 订阅：`observeCities()`、`observeCurrentCityId()` 用 DAO 的 Flow 实现即可，UI 已经订阅。
- 表名/索引/SQL 全归你们维护，其他模块只用本接口。

已提供给你们的现成资产：

- `InMemoryLocalStore` 可当作行为参考（判重、上限、删除回落策略）。
- 单元测试 `CityRepositoryTest` 通过接口驱动，换成 Room 实现后同测试应仍然通过。

如果要展示「实际 SQLite 文件、表结构、索引、DAO SQL」用于验收，请在自己模块内附
`app/schemas/`、导出 db 文件与查询截图——本部分不代劳，但接口默认值与 TTL 常量都已经按需求定好。

---

## 2. 服务器同学：`ImageRepository`

对应需求：FR-014—FR-016，API-017—019，HTTP 契约见 6.5。

- 三个方法对应 `POST /api/v1/images`、`GET /api/v1/cities/{cityId}/images`、`GET /api/v1/images/{imageId}`。
- 只消费 `CityRef`；不维护天气数据。
- 请求头：`Authorization: Bearer <演示会话令牌>`；上传另加 `Idempotency-Key`（超时重试复用同一键）。
- 错误映射：401→`Auth`、413→`Unavailable`（UI 提示「图片过大」）、415/422→`InvalidPayload`、
  429→`RateLimited`、5xx→`Network`。
- 图片展示库（如 Coil）请在你们 PR 里连同版本一起核验后再加依赖；本部分不预置图片库。

UI 侧预留：`HomeViewData.snapshotId` 与 `CityRef` 可直接作为图片页的入参键。

---

## 3. 大模型建议同学：`AdviceRepository`

2026-12-15：已新增 `BackendAdviceRepository` 与 `server/` DeepSeek 本机代理，默认由 `AppGraph` 装配。配置见 `server/ADVICE_README.md`。`AdviceWeather` 追加可空 `sunshineHours`（小时）与 `uvIndex`，旧调用不受影响；公共接口签名不变。当前待用户填写服务端密钥完成真实模型验收。

对应需求：FR-019—FR-021，API-020—022，请求/响应 JSON 见 6.6。

- 输入只读 `AdviceInput`（天气白名单）与 `scene`（commute/outdoor/general）；不得新增天气事实或预警。
- 同 `snapshotId` 30 分钟内复用结果；失败时返回 `source=RULE` 的本地降级，**不可标成 `AI`**。
- 每类文本 ≤120 字、总文本 ≤600 字；不合格按 `InvalidPayload` 处理。
- 现有 `RuleBasedAdviceRepository` 就是本地降级实现，可直接作为 fallback 组合：
  `BackendAdviceRepository(fallback = RuleBasedAdviceRepository())`。
- `AdviceSource` 已在 `model/EngagementModels.kt` 定义，UI 显示「AI 生成」还是「规则提示」由它决定。

---

## 4. 创新功能同学：`TravelWindowEvaluator`

对应需求：FR-017/FR-018（API-024），纯本地规则，**不联网、不调模型**。

- 输入：`List<HourlyDetail>`（原生小时，不是对齐后的 25 点）+ `UserPreferences` + `nowMillis`。
- 输出：`List<TravelWindow>`，区间左闭右开、至少 2 小时；指标缺失的时段不得推荐。
- 规则版本 `ruleVersion` 会被服务端邮件通知复用，改规则请在 PR 里说明版本变化。
- 偏好来自 `LocalStore.readPreferences()`（`comfortableMinC/comfortableMaxC`，默认 15/28）。

---

## 5. 大家共用的既有契约（不要改签名）

| 类型 | 位置 | 说明 |
|---|---|---|
| `AppResult<T>` / `AppError` | `core/` | 所有 Repository 返回值与错误枚举，新增错误需同时在 `AppError` 加枚举并在 PR 说明 |
| `CityRef` | `model/CityRef.kt` | 城市身份 = `provider:providerCityId`；坐标 WGS84；时区 IANA |
| `WeatherSnapshot` | `model/WeatherModels.kt` | 天气事实快照，含 `snapshotId`、TTL、`derived`、`schemaVersion` |
| `HourlyWeather` / `WeatherScreenData` / `WeatherDataSource` | `legacy/` | 旧契约，签名冻结，仅做兼容映射 |
| `DaySummary` | `model/EngagementModels.kt` | UI 日预报行（可空温度） |

## 6. 本部分（基本功能）完成范围

已实现：城市搜索与消歧、实时天气查询与指标展示（含缺失「暂无」）、刷新/并发/错误分类、
城市增删切换与启动恢复（依赖 LocalStore）、25 点趋势与时段分段、多日预报按实际天数展示、
数据来源与时间标注、25 点对齐与风级/天气码的单元测试。

不在本部分范围（按分工留给对应同学）：Room 建库与迁移、服务器与图片上传、AI 建议与后端代理、
出行窗口规则、QQ 邮箱订阅与定时邮件。
