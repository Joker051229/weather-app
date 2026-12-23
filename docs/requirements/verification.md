# 需求核验（基本功能部分）

> 历史交付记录：旧天气接口及演示数据已在后续源码清理中移除；当前文件位置和功能入口见 [功能代码导航与答辩说明](../功能代码导航与答辩说明.md)。

核验对象：《城市天气查询系统软件需求规格说明书》第四章 4.1—4.3（FR-001—FR-010）、第六章 API-001—013、
6.3 的 25 点兼容规则、6.7 的兼容方案、第五章 5.2—5.6 的分层与依赖要求、第八章相关非功能要求。

状态口径：

- **已实现**：代码在仓库中，纯逻辑部分有单元测试或离线自检；
- **已实现·待设备验证**：代码完成并通过编译，但本机没有 Android SDK，未跑 `assembleDebug`/真机；
- **依赖队友**：接口与占位实现已就位，等对应模块交付；
- **未做**：本部分明确不承担。

## 一、4.1 城市天气查询

| 编号 | 要求要点 | 实现位置 | 状态 | 说明 |
|---|---|---|---|---|
| FR-001 | trim、空串不请求、300ms 防抖、最多 20 条、显示省市/国家、按规范 ID 去重 | `ui/WeatherAppState.search`（防抖 300ms + 关键词变更后旧结果作废）、`data/repo/CityRepository.searchCities`（去重 + 上限）、`data/remote/OpenMeteoGateway.searchCityRefs`（count≤20、language=zh）、`CityRef.displayLabel`（名称·行政区·国家码） | 已实现·待设备验证 | 空结果、搜索失败在候选区给出明确文案，输入不清空 |
| FR-002 | 城市、温度、状态、图标、体感、湿度、风速 m/s、风力级、气压、来源/时间；缺失显示「暂无」；错误分类提示；不回退未标注 Demo | `ui/UiModels.HomeViewData.from`、`MainActivity.CurrentWeather`（四项指标 + 风速 m/s 在风力格 hint、气压标注「地面气压」）、`SourceFooter`（来源 + 更新时间 + 缓存标记）、`HttpJsonClient.mapHttpError` | 已实现·待设备验证 | 缺失值为 `null` → 「暂无」，旧模型不塞哨兵；Demo 源只在显式注入时使用 |
| FR-003 | 首载骨架、刷新保留旧值并标记、同城请求合并、手动刷新≥10s、按 cityId+requestId 提交、失败可重试、取消不报错 | `ui/WeatherAppState.loadWeather`（requestId + cityId 双校验、失败保留 `home`）、`data/repo/WeatherRepository.loadWeather`（Mutex + CompletableDeferred 合并同城请求）、`refresh()` 的 10s 节流与 `hint` 提示 | 已实现·待设备验证 | 慢响应不会覆盖新城市；刷新失败退化为行内提示，不整页清空 |

## 二、4.2 城市管理

| 编号 | 要求要点 | 实现位置 | 状态 | 说明 |
|---|---|---|---|---|
| FR-004 | 唯一键 provider+providerCityId、同名异地允许、最多 20、只存城市不伪造天气、重复提示 | `CityRepository.addCity`（`AddCityResult.Added/AlreadyExists`、`MAX_CITIES=20`）、`InMemoryLocalStore.insertCity`（按 id 判重） | 已实现·待设备验证 | 上限提示、重复提示、写入失败都返回明确错误 |
| FR-005 | 事务删除、删当前城选首项、删最后一城清空并取消请求、DB 失败回滚提示 | `CityRepository.removeCity` + `LocalStore.deleteCity`（内部保证当前选择一致）、`WeatherAppState` 收到 `CurrentCityState.Empty` 后清空 `snapshot`/UI、requestId 变旧即丢弃结果 | 已实现·待设备验证 | 事务与回滚语义由 SQLite 实现保证（接口已约定）；内存实现原子替换 |
| FR-006 | 行 key=cityId、缓存摘要标时间、切城先清异城视图、排序稳定 | `MainActivity.CityScreen`（`items(..., key = { it.id })`）、`CityUiState.summaries`（温度·状态·时间）、`WeatherAppState.observeCurrentCity`（切换即清 `snapshot` 与 UI） | 已实现·待设备验证 | 摘要来自 `LocalStore.readCache`，无缓存不显示 |
| FR-007 | 冷启动恢复城市与当前城、失效回落首项、首次安装不植入演示三城、配置变化保持、无网络可恢复 | `CityRepository.resolveStartupCity`、`ui/AppContainer`（进程级单例，转屏不丢状态）、`LocalStore` 契约 | 已实现（内存）/依赖队友（SQLite 持久化） | 进程被杀后的恢复必须等 Room 实现；当前进程内有效 |

## 三、4.3 天气趋势展示

| 编号 | 要求要点 | 实现位置 | 状态 | 说明 |
|---|---|---|---|---|
| FR-008 | 保留 `HourlyWeather(Long,Int)`、毫秒与 °C、升序、第 0→24 点差 24h、首页 8 点/详情 25 点、状态来自附加模型、覆盖不足不补假点、雨雪图标与输入相符 | `forecast/HourlyAligner`（精确样本优先、仅在相邻样本插值、不外推不补零、`derived` 标记）、`MainActivity` 首页 `take(8)`、`home.hourlyConditions`（原生小时状态） | 已实现（对齐逻辑有单元测试）/待设备验证 | 单测覆盖跨午夜、恒温、覆盖不足、重复时间戳；空/单点数据图表不崩 |
| FR-009 | 至少 3 天目标 5 天、按城市本地日期升序、max≥min、短响应按实际天数显示 | `OpenMeteoGateway.fetch(days=5)`、`LegacyMapper.daySummaries`（本地日期、无效高低温差值丢弃）、`daySectionTitle`（返回几天写几天） | 已实现·待设备验证 | 缺项用「暂无」，不伪造剩余天数 |
| FR-010 | 0—6/6—12/12—24 分段、不改底层 25 点、图轴随选段变化、显示城市时区、保留无障碍说明、返回恢复 | `model.HourRange`、`HourlyAligner.pointsOfRange`、`WeatherRepository.forecastView`（唯一判定口径）、`MainActivity.TrendScreen`（`hourLabel/dateTimeLabel` 按 `forecast.timezone` 格式化） | 已实现·待设备验证 | `TemperatureTrendChart` 的 `contentDescription` 保留 |

## 四、接口与架构要求

| 要求 | 结论 | 证据 |
|---|---|---|
| API-001 `getWeather(cityName): WeatherScreenData` 签名不变 | 满足 | `data/repo/RepositoryBackedWeatherDataSource` 实现 `WeatherDataSource`，失败抛 `WeatherDataException` |
| API-002 `searchCities(keyword): List<String>` 签名不变 | 满足 | 同上，返回「城市·行政区·国家」标签；同名多候选抛 `AmbiguousCity`，不默认选第一个 |
| API-003 `loadWeather(city, forceRefresh)` | 满足 | `WeatherRepository.loadWeather` |
| API-004 `searchCityRefs` | 满足 | `CitySearchGateway.searchCityRefs`（Open-Meteo 实现） |
| API-005 `getForecast(snapshot, range)` | 满足 | `WeatherRepository.forecastView` |
| API-006/007/008 `fetchCurrent/Hourly/Daily` | 满足（合并为一次请求） | `WeatherGateway.fetch` 一次返回 current+hourly+daily，TTL 分别记录 |
| API-009—013 城市增删/订阅/切换 | 满足 | `CityRepository`（+`observeCities`/`observeCurrentCity`） |
| 6.3 的 25 点派生策略 5 条 | 满足 | `HourlyAligner`：t0=当前观测、第 0 点真实温度、仅插值不补零、类别不插值、`derived` 与「按小时对齐估算」提示 |
| 5.3 Repository 统一校验/降级/DTO 转换，不静默回退 Demo | 满足 | 远程 DTO 只出现在 `OpenMeteoGateway`；缓存降级在 `WeatherRepository.doLoad` |
| 5.6 公共契约只依赖基础类型、模块不互相读内部列表 | 满足 | `core/`+`model/` 无 Android/Compose 依赖 |

## 五、非功能（与本部分相关）

| 要求 | 结论 | 说明 |
|---|---|---|
| 8.1 性能：10s 连接 / 15s 整体超时 | 满足 | `HttpJsonClient` 默认值 |
| 8.1 缓存优先、同城合并 | 满足 | `FRESH` 直接返回缓存；并发合并 |
| 8.2 稳定性：网络异常有分类提示、不崩溃 | 已实现·待设备验证 | 超时/DNS/5xx/429/401 分别映射 |
| 8.3 安全性：客户端不含供应商密钥 | 满足 | Open-Meteo 免费层无需 Key；无内嵌密钥 |
| 8.5 兼容性：minSdk 30、compileSdk 37 | 满足（编译验证） | 25 个源文件在 Kotlin 2.2.10 + Compose 插件下 0 error |
| 8.7 可扩展：供应商可替换 | 满足 | `WeatherGateway`/`CitySearchGateway` 接口 + `AppGraph` 装配点 |

## 六、本部分明确未做（按分工）

1. FR-011—013 SQLite 建库/缓存持久化/历史页（接口 `LocalStore` 已就位，历史列表 UI 未做）。
2. FR-014—016 图片上传/同城浏览/权限（`ImageRepository` 契约 + 占位实现）。
3. FR-017/018 出行窗口规则（`TravelWindowEvaluator` 契约 + 占位实现）。
4. FR-019—024 大模型建议（`AdviceRepository` 契约 + 本地规则降级）。
5. FR-028—033 QQ 邮箱订阅与邮件通知（仅保留 `EmailSubscriptionState` 模型）。

## 七、核验结论

- FR-001—FR-010 中，本部分承担的能力**全部有实现**；其中 25 点对齐、城市判重/上限/删除回退、
  天气码与风级换算有自动化验证；UI 行为未在真机执行（本机无 Android SDK）。
- 兼容性约束（API-001/002、`HourlyWeather`/`WeatherScreenData` 契约）全部满足，旧签名未改动。
- 与规格**刻意保持一致**的两处口径：日预报标题按实际返回天数（3 天写「未来3天」）；
  风速（m/s）与风力级（蒲福）分开呈现，不合并成一个数字。
