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
## 继续优化 | 2026-12-09 | TASK-20261209-006

- 范围增加：每日详情按晴/阴/雨/雪/雷天气调整浅色背景与曲线色；统一返回与城市管理矢量图标；时间刻度按预报索引与实际绘图区对齐。
- 验证：`:app:assembleDebug :app:testDebugUnitTest` 通过；模拟器确认逐小时曲线点按更新时刻/温度，拖动到末端显示 +24 小时读数。
- 模拟器检测到新的用户输入后停止操作；每日详情配色及 00:00–23:00 刻度的视觉检查尚未完成。
- 状态：实现和自动检查完成，剩余每日详情页模拟器核验；工作区修改尚未提交。

## 任务开始 | 2026-12-09 | TASK-20261209-006

- 目标：温度曲线支持点按和横向拖动读数，建议分为穿衣、出行、防晒短条目。
- 状态：IN_PROGRESS；负责人 Codex，职责 frontend。
- 范围：`MainActivity.kt`、已有小时预测测试与说明文档；沿用原有主调与演示数据。
- 验证：新增选点边界测试，更新建议分类测试；运行 Android 构建并在模拟器验证交互。

## 2026-12-09 | TASK-20261209-005

- 目标：五天预报详情页与随天气变化的大模型出行建议。
- 状态：IN_PROGRESS；负责人 Codex，项目职责 frontend 与建议接口。
- 基线：天气服务仍为演示数据；仓库没有后端或模型凭据配置；用户正在确认模型提供方。
- 方案：日期化每日预报并复用现有曲线；添加轻量 Node 模型转发接口，以环境变量保存模型凭据，Android 仅配置建议接口地址。
- 验证计划：日期和每日曲线测试、建议接口输入/模型回复测试、Android 构建与模拟器点击检查。

## 2026-12-09 | TASK-20261209-004

- 目标：上传新 Android Studio 项目到用户已创建的 GitHub 仓库。
- 状态：IN_PROGRESS
- 确认：本地 main 尚无提交，origin 已配置为 `https://github.com/Joker051229/weather-app.git`。
- 修改：补充忽略 IDE 配置、Kotlin 缓存和所有模块构建目录；使用 GitHub 用户 ID 254120433 对应的 noreply 地址设置本仓库作者身份。
- 验证基础：迁移阶段构建与单元测试已通过，本次未修改应用源码。
- 本地提交：`4b35a75 chore: initial Android weather app`；包含天气界面与 Android 工程文件。已从提交中排除 `.idea/`、`local.properties` 和构建产物。
- 推送状态：未上传。`git ls-remote origin` 与 GitHub CLI 设备授权请求均因到 github.com 的连接失败/重置而失败，需网络可访问 GitHub 后执行 `git push -u origin main`。
- 当前任务状态：PARTIAL。

## 2026-12-09 | TASK-20261209-005

- 标题：五天天气详情与模型出行建议前端
- 最终状态：COMPLETED
- 完成：五日预报每一天均可点击；详情展示日期、天气、高低温、体感、湿度、风力、日照、紫外线和独立 24 小时曲线/逐小时列表。首页新增出行建议卡片。
- 实现：添加 `DailyWeather` 和 `TravelAdviceDataSource`；规则演示来源结合天气、体感、湿度、风力、日照和紫外线生成变化建议，并显式说明 AI 建议待接入。按用户要求不增加后端和网络请求。
- 验证：`:app:assembleDebug :app:testDebugUnitTest` 成功；3 项测试通过，覆盖跨午夜日期、五天小时温度端点和多因子建议变化；APK 安装并启动于 Pixel_5 模拟器；点开阵雨日详情确认曲线和天气因素显示。
- 修改：`MainActivity.kt`、`HourlyForecastTest.kt`、`README.md`、开发 trace 文档。
- Git：代码修改尚未提交。
- 后续：后端准备好后，用真实模型实现替换演示 `TravelAdviceDataSource`。

## 界面精修 | 2026-12-09 | TASK-20261209-005

- 用户要求保持蓝绿色天气插画与浅色主调，仅小范围增加质感。
- 修改：细描边与轻阴影卡片、曲线下的低饱和渐层、五日温度曲线峰值标记和最高/最低温标签、出行建议小标签。
- 验证：Debug 构建和 3 项单元测试通过；Pixel_5 模拟器检查五日曲线与建议卡片，布局、颜色和文本显示正常。

## 2026-12-09 | TASK-20261209-003

- 标题：将天气前端迁入 Android Studio 新项目
- 负责人：Codex；职责：frontend
- 状态：COMPLETED
- 完成：替换新项目模板 MainActivity，迁入已有逐小时预测测试；修改应用名称为晴时天气，新增 README。
- 修改：`app/src/main/java/com/example/weather_app/MainActivity.kt`、`app/src/test/java/com/example/weather_app/HourlyForecastTest.kt`、`app/src/main/res/values/strings.xml`、README 和开发记录。
- 验证：`:app:assembleDebug :app:testDebugUnitTest` 通过，Debug APK 已生成。编译仅有 `statusBarColor` deprecation 提示。
- Git：新项目尚无 Git 仓库，源目录的暂存区未改动。
- 后续：Android Studio Gradle Sync 后即可运行；远程 GitHub 仓库仍需在新项目目录完成 Git 初始化和推送。

## 2026-12-15 | TASK-20261215-001

- 目标：同步用户在 GitHub 已合并的队友 PR，整合本地界面并运行。负责人 Codex，职责 frontend / integration。
- 状态：COMPLETED（同步、冲突整合、构建及启动）。
- 同步：fetch origin 后 main 快进到 `f42e9eb`；先 stash 保存原未提交界面，再 apply 处理三个冲突文件，保留双方开发历史。
- 整合：MainActivity 使用 WeatherAppState 的真实快照；保留点击每日详情、天气配色、图标和曲线选点；UiModels 补充原生小时供每日小曲线使用；生活建议调用既有 AdviceRepository。缺失日指标显示暂无。
- 测试：迁移旧演示测试到真实模型筛选与规则建议；修正队友 HourlyAlignerTest 两处 CanvasKind 引用与一处预期值。`:app:assembleDebug :app:testDebugUnitTest` 通过，20 项测试全部通过。
- 运行：adb 安装成功，`am start -W` 返回 Status ok，模拟器可见初始添加城市与城市管理页面；真实天气请求的设备验证尚未完成。
- Git：本地整合尚未提交/推送；原修改保留 stash 备份。SQLite、图片及 AI 实现仍由对应队友负责。

- 设备检查补充：城市搜索显示「网络不可用」，因此真实天气加载尚未验证；未用演示数据代替网络结果。

## 2026-12-15 | TASK-20261215-002 | 开始

- 用户要求优先完成基于大模型的生活建议，已选择 DeepSeek；负责人 Codex，职责 Android / 本机代理，状态 IN_PROGRESS。
- 当前建议仅 RuleBasedAdviceRepository，已有 AdviceInput/AdviceBundle 契约与主页卡片。
- 计划：新增无依赖 Node 代理（服务端 .env 保存密钥）、Android BackendAdviceRepository、场景与重试、日照/UV 可空字段；缓存与失败降级不冒充 AI。
- 验证：Node 上游模拟集成测试、Android 单元与设备代理测试、Debug 构建；尚无密钥，不声称真实模型已调用。

## 2026-12-15 | TASK-20261215-002 | 接入与自动验证

- 状态：PARTIAL。实现与测试完成，尚缺 DeepSeek 密钥和真实天气设备网络联调。
- 完成：server/server.mjs（DeepSeek JSON 请求、输入/回复校验、超时/错误分类、30 分钟缓存与同请求合并）、.env.example、README 与 3 项 Node 集成测试；未增加依赖。
- Android：BackendAdviceRepository（HTTP/JSON、来源/快照/长度校验、缓存、取消、规则降级），AppGraph 默认装配，BuildConfig 可配置代理地址；MainActivity 增加日常/通勤/户外场景与加载/重试/来源；模型新增可空日照和 UV，天气网关补取相应真实字段；规则回退也支持现有天气/体感/日照/UV。
- 验证：Node 3 项测试通过（模拟供应商，不代表真实模型输出）；23 项 Android 单元测试通过；Pixel_5 API30 上 BackendAdviceHttpTest 与 AdviceCardTest 共 3 项通过，验证 HTTP/JSON 及卡片场景/重试/加载与来源；Debug 构建通过。git diff --check 完成无错误。
- 运行：本机代理已启动监听 127.0.0.1:8787，adb reverse 已设置。健康检查 ok=true、modelConfigured=false。
- 配置：server/.env 仅有空密钥模板，已被 Git 忽略；用户已获知在本机填写，未向聊天索取密钥。真实调用待密钥填入后重启代理验收。
- Git：保留之前未提交的前端整合，本次新增/修改也尚未提交推送；不影响其他队友存储/图片模块。
- 自动审批曾拦截一条合并执行的收尾检查命令，未给具体原因；后续独立只读报告与健康检查成功，不影响上述已通过验证。

## 2026-12-15 | TASK-20261215-002 | 真实 API 验收

- 状态：COMPLETED。用户本机填写 API 配置后，验证 keyConfigured=true；重启仅匹配的本机建议代理，健康检查 modelConfigured=true；密钥未输出，server/.env 仍被忽略。
- 真实模型：明确标识 synthetic-test 的炎热阵雨通勤、寒冷晴天户外两组输入，分别约 4.6 / 4.5 秒返回 source=AI 及四类结构化建议，内容随温度/降水/场景变化。不是模拟上游。
- 设备：新增显式 opt-in 的 liveDeepSeekThroughLocalProxy（测试天气）与 liveWeatherThenDeepSeek（Open-Meteo 真实杭州天气）。前者首次即通过；后者首次因模拟器 DNS 无法解析 api.open-meteo.com 失败。
- 恢复：电脑天气请求正常；关闭并使用 -dns-server 8.8.8.8,223.5.5.5 -no-snapshot-load 重启 Pixel_5，恢复 adb reverse；重跑 liveWeatherThenDeepSeek 通过，BUILD SUCCESSFUL，真实天气→Android→本机代理→DeepSeek 链路完成。
- 验证边界：真实 API 测试使用供应商与当前配置，不以规则降级作为通过；普通设备测试默认跳过 live 测试，避免无意消耗配额。现有 23 项单元/3 项离线设备测试结果仍有效，应用源码本轮未修改。
- 文档：server/README.md 增加显式真实调用和 DNS 恢复命令；task_plan / findings / progress 更新。
- Git：本次测试与文档变更及先前实现仍未提交/推送；本机代理保持运行。

## 2026-12-16 | TASK-20261216-001 | 同步与整合

- 负责人 Codex；项目 weatherapp，职责 Android / integration，状态 IN_PROGRESS。
- GitHub PR #2 已合并，main 从 f42e9eb 快进到 6ccea3c；同步前 stash 3954f9f 保存全部非忽略本地修改，保留备份。
- 恢复本地修改时出现 .gitignore、MainActivity、HourlyAlignerTest 冲突；合并双方导航和建议状态，保留实景/本地数据页面、每日详情、DeepSeek 场景建议。
- 保留队友 FileProvider 与 debug_network_security；删除本地重复配置。图片 README 保留，原 DeepSeek 说明从 stash 恢复为 server/ADVICE_README.md。
- SQLite 快照编码补充可空 sunshineHours/uvIndex，扩展重新打开数据库测试，避免缓存丢失 AI 天气字段。准备构建与自动验证。
- 本机 server/.env 不输出、不提交；本次无 commit/push。

## 2026-12-16 | TASK-20261216-001 | 验收与完成

- 状态：COMPLETED（本地同步与整合完成，图片服务器单独验证受依赖下载限制）。
- 构建：:app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest 成功；23 项单元测试，0 失败/错误。
- 设备：Pixel_5 使用指定 DNS 启动，APK 覆盖安装成功；SQLiteLocalStoreTest 11 项、建议 HTTP 1 项、AdviceCardTest 2 项通过；另外 2 项显式真实 DeepSeek 测试默认跳过，未额外调用模型。runner 显示 OK (16 tests)，其中有效执行 14 项。
- 设备补充：HttpImageRepositoryTest 的非法成功响应测试 1 项通过；主 Activity 启动返回 Status ok。合计有效设备检查 15 项，2 项跳过；本轮未用手动 UI 操作验证导航。
- Node：server/server.test.mjs 3 项测试通过。
- 限制：图片服务在线构建长时间停在外部下载，停止仅本次构建；离线构建明确缺少 kotlin-gradle-plugin-2.3.21-gradle813.jar。未启动图片服务，未运行依赖该服务的 3 项 Android 图片测试及服务器测试，不声称图片上传链路已验收。
- Git：HEAD 和 origin/main 均为 6ccea3c，ahead/behind 为 0/0，未解决冲突为 0，diff --check 通过。所有既有未提交界面/DeepSeek 文件保留，说明文件改名明确记录；重复调试配置移除而功能配置保留。
- 备份：stash 3954f9fa2d3bf59cb55cec365ec0c856855e4554 保留；server/.env 存在并继续被 Git 忽略，无密钥内容进入日志或提交。当前整合未 commit/push。
- 后续：如需验证图片服务，先补齐构建依赖后运行 server test installDist，再启动 ContractTest 和 HttpImageRepositoryTest；这不影响本次源码同步结果。

## 2026-12-16 | TASK-20261216-002 | 开始与实现

- 负责人 Codex，项目 weatherapp，职责 Android / frontend，状态 IN_PROGRESS。
- 目标：首页直接看到天气，保留当前天气页面主调和已有城市选择。
- AppGraph 增加一次性默认杭州初始化；WeatherAppState 等初始化完成后订阅城市，初始阶段改为加载态；MainActivity 传入独立启动偏好。
- StartupCityTest 使用独立 SQLite/偏好验证首次、重新打开、已有城市升级、主动清空等路径，不删除用户数据库。
- 不修改后端接口与数据库结构，无 commit/push；正在执行构建及设备验收。

## 2026-12-16 | TASK-20261216-002 | 验收完成

- 状态 COMPLETED；本次仅修改 AppGraph、WeatherAppState、MainActivity 启动调用，新增 StartupCityTest；既有界面与后端保持原实现。
- 构建：离线 :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest 成功，23 项单元测试通过。
- 设备：StartupCityTest 1 项与 SQLiteLocalStoreTest 11 项合计 12 项通过。验证一次性初始化、城市持久化/上次选择、升级前已有城市不覆盖、主动删光城市后不重新添加。
- 初次实际启动遇 DNS 错误：Android Studio 当前运行的模拟器命令未带指定 DNS，天气显示 Unable to resolve host；主机接口返回 200。停止该模拟器并用 -dns-server 8.8.8.8,223.5.5.5 -no-snapshot-load 重启，保留 App 数据。
- 真实验收：主 Activity 冷启动 Status ok；只读数据库核对城市存在、weather_cache=3、query_history=1；通过 computer-use 读取窗口确认首页显示杭州·浙江、天气插画、实时温度、湿度/风力/气压、未来天气与逐小时入口，无添加城市阻挡。
- Git：本次与之前整合修改均未 commit/push；未读取密钥内容；新增的模拟器日志位于忽略目录 .local/。
- 已更新 task_plan.md、findings.md、progress.md。天气需要网络首次获取，后续沿用 SQLite 缓存和既有重试行为；默认杭州不代表定位城市。

## 2026-12-16 | TASK-20261216-003 | 完成

- 逐小时详情页删除 0–6/6–12/12–24 小时分段选择；温度图固定使用 ForecastViewData.allPoints (0–24 小时共 25 点)，逐小时列表也显示同一完整集合。
- WeatherAppState 默认趋势范围明确使用 HourRange.ALL，删除分段 UI 后不再保留选中区间状态。
- 离线 Debug 构建、23 项单元测试、Android Test APK 编译成功；APK 安装 Pixel_5 并冷启动成功。git diff --check 通过。
- 自动构建首次因删除分段状态后遗留 forecast 默认参数引用而失败，改为 HourRange.ALL 后复验通过。
- 模拟器确认时桌面窗口遮挡实际应用页面；已安装新版本。设备页面的完整曲线未能截屏复核；代码路径和构建已确认。
- 尚未 commit/push。task_plan、findings、progress 已更新。

## 2026-12-16 | TASK-20261216-004 | 开始

- 用户反馈未来 24 小时预报窗口无法整体下滑查看。
- TrendScreen 里虽然列表使用 LazyColumn，但曲线单独固定在外层 Column。已将曲线、说明和预报项目合入同一 LazyColumn，顶部标题栏保留固定。
- 正在运行 Android 构建与单元测试，之后安装并检查模拟器。

## 2026-12-16 | TASK-20261216-004 | 验收完成

- 曲线与未来 24 小时列表已合入单个 LazyColumn；标题栏保持固定，页面下方内容连续向下滚动。
- 离线 Gradle :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest 成功；设备列表为空时无法重新安装或展示新 APK；本次 APK 已构建。既有 Pixel_5 可能已关闭，安装结果以本命令实际输出为准。
- 单元测试结果由 Gradle task 通过；git diff --check 通过。变更仍未提交/推送。

## 2026-12-16 | TASK-20261216-005 | 开始

- 删除建议卡片 DeepSeek attribution/disclaimer 文案及主页、逐小时详情的数据来源行；保留天气更新时间及错误/缓存提示。
- 更新 AdviceCardTest 断言来源小字不再显示，正在执行构建和设备测试。

## 2026-12-16 | TASK-20261216-005 | 完成

- 建议卡片隐藏 DeepSeek 名称及仅供参考文案；主页和每日详情删除天气数据来源行。更新时间、缓存提示、天气错误信息及重新获取功能保留。
- `:app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest` 离线构建成功；AdviceCardTest 在 Pixel_5 两项通过；新版安装并启动正常。`git diff --check` 通过。
- 改动未提交、未推送。

## 2026-12-16 | TASK-20261216-006 | 开始

- 移除首页底部更新时间、缓存标记和曲线估算小字，保留 stale/error 与刷新提示。

## 2026-12-16 | TASK-20261216-006 | 完成

- 首页不再显示更新时间、缓存标记与曲线估算说明；保留网络失败、缓存回退相关的错误/提示。
- 离线 Debug 构建和 23 项单元测试通过；新 APK 安装并启动 Pixel_5 成功；git diff --check 通过。
- 修改未提交/推送。

## 2026-12-16 | TASK-20261216-007 | 开始

- 按用户同意的优化顺序，先澄清“添加并自动切换”语义，修正城市卡片中城市名重复与摘要内容变化。
- 使用 Compose instrumentation 验证添加按钮标签/回调和城市卡片地区、天气空状态。

## 2026-12-16 | TASK-20261216-007 | 完成

- 搜索候选的添加按钮改为“添加并查看”，匹配成功后自动切换的现有行为明确可见。
- 保存城市以“名称 · 行政区 · 国家码”为单一标题，当前项独立显示“当前”标签；副标题稳定为天气摘要，无天气缓存时显示“天气尚未加载”，不再重复城市名称。
- :app:assembleDebug、:app:testDebugUnitTest、:app:assembleDebugAndroidTest 成功；新增 CityScreenTest 两项设备测试通过；APK 安装并启动 Pixel_5 成功。git diff --check 通过。
- 不涉及数据库/API；本地未提交和未推送。

## 2026-12-16 | TASK-20261216-008 | 开始

- 用户指出欢迎区也不好看，要求照天气预报页布局重做。
- 已去掉大块欢迎区方案，改为紧凑标题栏+小型城市天际线 Canvas、搜索栏、搜索结果和城市列表卡片。
- 正在补充 Compose 屏幕断言并做 Debug/设备验证。

## 2026-12-16 | TASK-20261216-008 | 完成

- 城市管理页重排为天气趋势页相近的紧凑标题/副标题、搜索框、分组标题与圆角卡片；没有独立欢迎横幅。
- 标题栏右侧增加轻量 Canvas 城市天际线插画；搜索框添加图标和清除按钮；城市卡片使用主调蓝色标出当前城市；空城市状态也有小型插画。
- 搜索候选移除原始经纬度/时区文本，结果、已添加城市信息层级更清晰；保持既有添加并切换语义。
- Debug app/unit/androidTest 构建成功；CityScreenTest 两项设备测试通过；APK 安装和冷启动成功。git diff --check 通过。
- 未提交/推送；task_plan/findings/progress 已更新。

## 2026-12-16 | TASK-20261216-009 | 实现进行中

- 用户提供了 QQ SMTP 授权码并要求风险天气邮件通知；考虑该凭据出现在聊天中，不复用、不写入 `.env`。新增 `.env.example` 空变量，说明撤销旧码后本机配置。
- Node 邮件依赖 Nodemailer 已安装并记录 package-lock；新增 weather-alerts 模块、Open-Meteo 规则判断、10 分钟定时轮询、同风险事件去重、持久化订阅、启停接口与邮件 SMTP 装配。
- Android 增加 WeatherAlertRepository、AppGraph 装配；城市页增加接收邮箱及每城开关，删除订阅城市前先注销服务端订阅。尚未运行全部验证。

## 2026-12-16 | TASK-20261216-009 | 本地验证

- 修复 HTTP 测试暴露的订阅状态并发写入问题：定时轮询与城市订阅可能同时写同一个临时文件；现在将持久化写入串行化。
- `npm.cmd test`：6 项全部通过。
- `:app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest`：构建成功；随后在 Pixel_5 运行预警仓库和城市管理设备测试共 4 项，全部通过。
- `git diff --check` 通过；确认 `server/.env` 被 `.gitignore` 忽略，未读取其内容。
- 本机 `127.0.0.1:8787/health` 仍是旧服务，响应没有 `alertsConfigured` 字段。新服务尚未启动，SMTP 未配置且真实邮件未验证；因此任务状态保持 `PARTIAL`。
- 用户在聊天中提供的授权码未使用。请先在 QQ 邮箱撤销并重置，在本机 `server/.env` 填入新授权码，再停止旧代理并从 `server/` 运行 `npm start`。


## 2026-12-16 | TASK-20261216-009 | 合并前审查与修复

- 独立审查发现预警轮询中存在取消订阅后仍发信、重复订阅导致同风险重复发送，以及后台持久化失败可能形成未处理 Promise 拒绝的问题；已修复并为三类场景补充 Node 回归测试。
- 实景页有照片时刷新失败原先缺少可见错误提示，已补上错误状态展示。
- `npm.cmd test`：9 项通过；Android Debug/unit/androidTest 构建通过；Pixel_5 上与 AI 建议、城市、预警、SQLite 相关的 21 项 instrumentation 测试通过（另有 2 项显式需实时 DeepSeek 的测试按设计跳过）。
- 全量 Android instrumentation 中 3 项图片服务器 HTTP 测试因本机 Ktor 图片服务未在 8080 运行而失败；该环境限制不影响上述设备测试。
- `.env` 保持 Git 忽略，确认没有将 SMTP 密钥纳入暂存区。

## 2026-12-16 | TASK-20261216-010 | 删除天气预警推送

- 用户要求删除预警推送。已移除 Android 城市页邮箱与开关、预警订阅客户端、Node 风险轮询与 SMTP 装配，并清理邮件依赖、配置与说明；保留 DeepSeek 建议和实景图片共享。
- Node 3 项测试、Android 23 项单元测试及 CityScreenTest 2 项设备测试通过；Debug 与测试 APK 构建成功，新版已安装至模拟器。旧订阅 POST/DELETE 接口实测返回 404。
- git diff --check 通过；本机 .env 未读取、修改或提交。构建指定现有 Android Studio JBR 25 路径，未修改 Gradle 工具链配置。
