# 晴时天气 App

Android 原生 Kotlin + Jetpack Compose 天气课程项目。天气首页参考 [FengYunWeather](https://github.com/wdsqjq/FengYunWeather) 的全屏场景构图，插画与天气图标使用 Compose Canvas 绘制。

## 运行

Android Studio 打开本目录，同步 Gradle 后运行 `app`。

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
```

APK：`app/build/outputs/apk/debug/app-debug.apk`。需要 `android.permission.INTERNET`（已在清单中声明）。

## 当前数据来源

- 天气与城市检索接入 **Open-Meteo**（免费层，无需 API Key）：
  - 地理检索 `geocoding-api.open-meteo.com/v1/search`
  - 天气 `api.open-meteo.com/v1/forecast`（current + hourly + daily 一次取回）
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
├── data/local/               # LocalStore 契约 + InMemoryLocalStore（待替换为 SQLite）
├── data/repo/                # CityRepository、WeatherRepository、LegacyMapper
│                             # ImageRepository、AdviceRepository（队友模块接缝）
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
