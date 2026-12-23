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

本项目支持手机 SQLite 持久化、独立 Ktor 图片服务器、上传前照片预览，以及同城图片列表和详情。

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
- 搜索「湖南」等省级名称时，App 从离线目录列出本省市州。带省名的城市搜索用行政区域消歧。目录的标识、坐标和名单来源见[地名数据声明](app/src/main/resources/THIRD-PARTY-GEODATA.txt)。
- 逐小时预报显示当前城市快照中的原始整点值，温度和天气状态按同一时间戳配对。
- 上层只依赖 `WeatherGateway` / `CitySearchGateway` 接口，换供应商只需新增实现并在 `ui/AppGraph.kt` 装配。
- 真实服务失败时走缓存或分类错误；未使用的演示天气数据源和旧接口适配层已移除。

## 代码结构（基本功能部分）

```
app/src/main/java/com/example/weather_app/
├── MainActivity.kt           # Android 启动入口，业务页面已按功能拆分
├── core/                     # AppResult、AppError
├── model/                    # 天气、趋势、图片、生活建议、本地数据等独立模型
├── HourlyWeather.kt          # 温度图使用的逐小时温度点
├── forecast/                 # 25 点对齐、WMO 天气码、蒲福风级
├── data/remote/              # HttpJsonClient、OpenMeteoGateway
├── data/local/               # LocalStore 契约、SQLiteLocalStore、JSON 缓存编解码
├── data/repo/                # CityRepository、WeatherRepository、DailyForecastMapper
│                             # HttpImageRepository、图片连接配置、AdviceRepository
├── domain/                   # TravelWindowEvaluator（创新项接缝）
└── ui/
    ├── WeatherApp.kt         # 页面导航与功能装配
    ├── home/                 # 天气首页、实时天气卡片、天气插画
    ├── city/                 # 城市查询、添加、切换、删除
    ├── forecast/             # 逐小时、多日预报、每日详情、交互温度曲线
    ├── advice/               # 智能生活建议状态与卡片
    ├── common/               # 共享天气图标、颜色、时区格式化
    ├── ImageShareScreen.kt   # 实景分享
    ├── LocalDataScreen.kt    # 本地缓存与查询记录
    └── AppGraph.kt           # Repository 装配；WeatherAppState 管理城市与天气状态
```

按功能查找源码、核心函数入口和答辩讲解顺序见 [功能代码导航与答辩说明](docs/功能代码导航与答辩说明.md)。各功能入口与关键步骤已补充中文注释。

模块分工与对接方式见 [`docs/integration/team-contracts.md`](docs/integration/team-contracts.md)，
分层与关键规则见 [`docs/architecture/architecture.md`](docs/architecture/architecture.md)。

## 关键约定

- 城市身份是 `provider + providerCityId`，显示名不作主键；同名城市靠行政区区分，最多 20 个。
- 天气指标缺失时显示「暂无」，不用 0 或假数据兜底。
- 首页和趋势图使用未来 24 小时内的原始逐小时样本，按时间排序并去重；`HourlyWeather` 的单位为毫秒时间戳与摄氏度。
- `HourlyAligner` 保留为生活建议的未来温差计算提供对齐数据；非整点仅在完整相邻样本间插值，覆盖不足返回不可用。

## 协作

每人从最新 `main` 创建任务分支，用 `git add 文件路径` 选择自己的改动，提交并推送分支，再通过 Pull Request 合并。不要提交 `local.properties`、构建产物或密钥。

## 本地界面整合

保留每日预报按钮、每日温度曲线、曲线点按与拖动读数、天气配色及生活建议卡片。页面使用真实快照；每日接口未提供的指标显示暂无，不生成演示值。生活建议通过 AppGraph.adviceRepository 调用本机 DeepSeek 代理；配置密钥后生成 AI 建议，失败时明确标注本地规则。

## 首页生活建议展示

Android App 在天气首页直接展示日常、通勤、户外三组建议，每组包含穿衣、出行、户外和温差四项；无须点击场景切换按钮。Android 界面位于 `ui/advice/LifeAdviceCard.kt`，三个场景的请求由 `LifeAdviceState.kt` 统一加载。天气更新或切换城市时重新加载，模型接口不可用时各组使用规则建议。

## 源码清理说明

当前交付保留 Android App、生活建议后端、图片共享服务器和有效业务测试。未使用的微信小程序源码、默认 Compose 主题、两个模板测试及旧天气接口/演示数据已移除；小程序原版本可从 Git 历史恢复。`HourlyWeather.kt` 与 `DailyForecastMapper.kt` 保留原页面依赖的数据结构和日期转换。

`docs/development-trace/`、部分早期对接/验证文档记录历史实现；当前功能入口以[功能代码导航与答辩说明](docs/功能代码导航与答辩说明.md)为准。构建缓存由 `.gitignore` 排除，模型密钥、数据库和本机配置不提交仓库。

## 天气预报曲线

多日预报使用横向日期列和最高/最低温双曲线，点击日期进入每日详情。逐小时页将时间、天气图标、温度点、风速及降水概率对齐在同一横滑卡片中，点击选中时刻，长按曲线后拖动可连续读数。卡片沿用蓝绿配色；曲线只平滑连接真实采样点，不生成额外预报值。
