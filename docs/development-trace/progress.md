# 开发过程记录

## 2026-12-12 | TASK-20261212-001

- 目标：按《城市天气查询系统软件需求规格说明书》实现「基本功能」部分，并为其余模块留出对接接缝。
- 状态：COMPLETED（本地实现与文档；未执行 Git 提交/推送）
- 修改（新增）：`core/`（AppResult/AppError）、`model/`（CityRef、WeatherModels、EngagementModels）、
  `legacy/LegacyWeatherContract.kt`（旧契约迁出 MainActivity，签名不变）、`forecast/`（HourlyAligner、
  WeatherCodes、WindScale）、`data/remote/`（HttpJsonClient、WeatherGateway、OpenMeteoGateway）、
  `data/local/`（LocalStore 契约 + InMemoryLocalStore）、`data/repo/`（CityRepository、WeatherRepository、
  LegacyMapper、RepositoryBackedWeatherDataSource、ImageRepository、AdviceRepository）、
  `domain/TravelWindowEvaluator.kt`、`ui/`（AppGraph、WeatherAppState、UiModels）。
- 修改（既有）：`MainActivity.kt` 接线到 AppGraph/WeatherAppState（保留原有 Canvas 视觉），
  城市页改为真实候选搜索、趋势页增加 0—6/6—12/12—24 分段、日预报改为可空温度与真实天数；
  `AndroidManifest.xml` 增加 `INTERNET` 权限。
- 测试：新增 `HourlyAlignerTest`（25 点/跨午夜/覆盖不足/重复时间戳/风级/天气码/区间）、
  `CityRepositoryTest`（判重/上限/删除后选择/空库启动）。
- 文档：`docs/architecture/architecture.md`、`docs/integration/team-contracts.md`。
- 验证：
  - 纯逻辑层（21 个文件，不含 Compose UI）用 Kotlin 2.2.10 编译器离线编译通过，并跑 25 项自检全 PASS；
  - 全部 25 个源文件用 Kotlin 2.2.10 + 真实 androidx AAR + Compose 编译器插件编译通过（0 error，1 条
    `java.net.URL(String)` deprecated 警告，属 JDK 20+ 提示，Android 可用）；
  - 本机无 Android SDK，未执行 `:app:assembleDebug` 与真机运行。
- 代码审查（第二轮修正）：`temperatureRange` 的 `roundToInt` 调用方式、刷新失败保留旧快照、
  搜索旧结果作废、刷新节流提示改在首页可见、AppGraph 提升为进程级单例（`ui/AppContainer.kt`，
  转屏不丢状态）、趋势页统一走 `WeatherRepository.forecastView`、城市订阅失败态可重试、
  日预报标题按「含今天」修正、城市行改用首字母占位。
- 待办：数据库（LocalStore）、图片（ImageRepository）、AI 建议（AdviceRepository）、
  出行窗口（TravelWindowEvaluator）四个实现由对应同学交付，替换 `AppGraph` 一行即可。

## 2026-12-09 | TASK-20261209-004

- 目标：上传新 Android Studio 项目到用户已创建的 GitHub 仓库。
- 状态：IN_PROGRESS
- 确认：本地 main 尚无提交，origin 已配置为 `https://github.com/Joker051229/weather-app.git`。
- 修改：补充忽略 IDE 配置、Kotlin 缓存和所有模块构建目录；使用 GitHub 用户 ID 254120433 对应的 noreply 地址设置本仓库作者身份。
- 验证基础：迁移阶段构建与单元测试已通过，本次未修改应用源码。

## 2026-12-09 | TASK-20261209-003

- 标题：将天气前端迁入 Android Studio 新项目
- 负责人：Codex；职责：frontend
- 状态：COMPLETED
- 完成：替换新项目模板 MainActivity，迁入已有逐小时预测测试；修改应用名称为晴时天气，新增 README。
- 修改：`app/src/main/java/com/example/weather_app/MainActivity.kt`、`app/src/test/java/com/example/weather_app/HourlyForecastTest.kt`、`app/src/main/res/values/strings.xml`、README 和开发记录。
- 验证：`:app:assembleDebug :app:testDebugUnitTest` 通过，Debug APK 已生成。编译仅有 `statusBarColor` deprecation 提示。
- Git：新项目尚无 Git 仓库，源目录的暂存区未改动。
- 后续：Android Studio Gradle Sync 后即可运行；远程 GitHub 仓库仍需在新项目目录完成 Git 初始化和推送。
