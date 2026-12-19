# 晴时天气 App

DeepSeek 智能生活建议的本机配置见 [server/ADVICE_README.md](server/ADVICE_README.md)。仅在服务端 `server/.env` 配置模型密钥。

Android 原生 Kotlin + Jetpack Compose 天气课程项目。天气首页参考 [FengYunWeather](https://github.com/wdsqjq/FengYunWeather) 的全屏场景构图，插画与天气图标使用 Compose Canvas 绘制。

## 运行

Android Studio 打开本目录，同步 Gradle 后运行 `app`。

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
```

APK：`app/build/outputs/apk/debug/app-debug.apk`。需要 `android.permission.INTERNET`（已在清单中声明）。

## SQLite 与实景图片共享

本次交付包含手机 SQLite 持久化、独立 Ktor 图片服务器，以及 App 的选图确认上传、同城图片列表和详情。

- [SQLite 本地存储与验证步骤](docs/integration/sqlite-local-storage.md)：自动建库、四张业务表、持久化接入、重启恢复和测试。
- [服务器本地部署说明](server/README.md)：环境准备、构建启动、模拟器连接、配置、数据备份和后续迁移。

模拟器已启动且配置好 `JAVA_HOME` 后，执行 `.\scripts\start-local-preview.ps1` 可构建并启动图片服务、安装 App、转发端口并配置本地连接。打开 App 的“实景”即可联调。
- [模块集成说明](docs/integration/local-storage-images.md)及[48 项测试与截图记录](docs/verification/local-integration.md)。

手机 `weather_app.db` 在设备私有目录自动创建；服务器另存 `weather_server.db` 和 `images/`。克隆源码后各自初始化，无需下载或手动导入数据库文件。

## 当前数据来源

- 天气与城市检索接入 **Open-Meteo**（免费层，无需 API Key）：
  - 地理检索 `geocoding-api.open-meteo.com/v1/search`
  - 天气 `api.open-meteo.com/v1/forecast`（current + hourly + daily 一次取回）
  - 能见度取当前天气（米转千米）；日出日落取每日预报并按城市时区展示。
  - AQI（美国口径）和 PM2.5 来自 [Open-Meteo Air Quality API / CAMS ENSEMBLE](https://open-meteo.com/en/docs/air-quality-api) 模型估计；该接口失败时其他天气照常展示。
- 首页“出行天气窗口”根据原生逐小时预报，在未来24小时的白天找至少连续2小时满足舒适温度、降雨概率<30%、风速<8 m/s 的时段。舒适温度可在卡片调整并保存到本机；过期或缺少必要数据的时段不推荐。
- 上层只依赖 `WeatherGateway` / `CitySearchGateway` 接口，换供应商只需新增实现并在 `ui/AppGraph.kt` 装配。
- 演示数据 `DemoWeatherDataSource` 只在显式注入时使用；真实服务失败时走缓存或分类错误，不会静默回退演示源。

## 代码结构（基本功能部分）

```
app/src/main/java/com/example/weather_app/
├── MainActivity.kt           # Compose 页面（首页 / 城市 / 趋势）
├── core/                     # AppResult、AppError
├── model/                    # CityRef、WeatherSnapshot、日预报、队友模块模型
├── legacy/                   # 旧契约（CityWeather/HourlyWeather/WeatherScreenData/WeatherDataSource）
├── forecast/                 # 25 点对齐、WMO 天气码、蒲福风级
├── data/remote/              # HttpJsonClient、OpenMeteoGateway
├── data/local/               # LocalStore 契约、SQLiteLocalStore、JSON 缓存编解码
├── data/repo/                # CityRepository、WeatherRepository、LegacyMapper
│                             # HttpImageRepository、图片连接配置、AdviceRepository
├── domain/                   # TravelWindowEvaluator（创新项接缝）
└── ui/                       # AppGraph（装配点）、WeatherAppState（页面状态机）、UiModels
```

模块分工与对接方式见 [`docs/integration/team-contracts.md`](docs/integration/team-contracts.md)，
分层与关键规则见 [`docs/architecture/architecture.md`](docs/architecture/architecture.md)。

## 关键约定

- 城市身份是 `provider + providerCityId`，显示名不作主键；同名城市靠行政区区分，最多 20 个。
- 天气指标缺失时显示「暂无」，不用 0 或假数据兜底；旧模型的 Int 字段不塞哨兵值。
- `WeatherScreenData.hourlyForecast` 仍按时间升序包含当前至 +24 小时的 25 个点
  （`HourlyWeather(timeMillis, temperature)`，毫秒 + 摄氏度），由 `HourlyAligner` 生成：
  整点样本直接取，非整点仅在相邻样本间线性插值，覆盖不足则趋势不可用。

## 协作

每人从最新 `main` 创建任务分支，用 `git add 文件路径` 选择自己的改动，提交并推送分支，再通过 Pull Request 合并。不要提交 `local.properties`、构建产物或密钥。

## 本地界面整合

保留每日预报按钮、每日温度曲线、曲线点按与拖动读数、天气配色及生活建议卡片。页面使用真实快照；每日接口未提供的指标显示暂无，不生成演示值。生活建议通过 AppGraph.adviceRepository 调用本机 DeepSeek 代理；配置密钥后生成 AI 建议，失败时明确标注本地规则。
