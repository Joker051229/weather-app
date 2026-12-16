# 技术发现

## 2026-12-09 | TASK-20261209-003

- Android Studio 最近打开的项目为 `E:\android studio\project\weatherapp`，显示名称为 `weather-app`，包名 `com.example.weather_app`。
- 模板已包含 Compose Material3、Activity Compose 和 JUnit，无需为页面迁移添加依赖。
- 新项目使用 AGP 9.3.3、Gradle 9.5.0 和 compileSdk 37，保持其现有配置。
- 迁入 MainActivity 和逐小时预测测试时，仅替换 package 声明；保留演示数据和 `WeatherDataSource` 契约。
# 2026-12-09 | TASK-20261209-005

- 用户确认目前没有后端，本任务只完成前端。
- 每日预报扩展为带真实日期和独立小时序列的 `DailyWeather`；模拟数据按当天最低/最高温绘制 24 个整点温度。
- `TravelAdviceDataSource` 定义建议契约；`DemoTravelAdviceDataSource` 按天气、体感温度、湿度、风力、日照和紫外线组成动态规则建议。
- 页面清楚标记当前建议是基础演示，AI 建议待后端接入；无 API key、无网络请求。

## 2026-12-15 | TASK-20261215-001

- PR #1 已由用户在 GitHub 合并；本地 main 从 `4b35a75` 快进到 `f42e9eb`。
- 旧界面基于演示 DailyWeather，与队友冻结的 legacy 契约不兼容；整合保留 legacy 签名，日详情直接按城市时区筛选 WeatherSnapshot 原生小时，不补造缺失天气。
- 建议卡片接到 AppGraph.adviceRepository，来源为 RULE 时明确显示本地规则；未接入模型。
- 队友测试 CanvasKind 位于 forecast 顶层，且精确小时样本的第 1 点应为 11℃；修正测试引用和预期，未改对齐算法。
- 原未提交修改已备份为 stash `8b78f55e057c6fd716bd85136842cd28791ccdf0`，未删除备份。

## 2026-12-15 | TASK-20261215-002

- 用户选择 DeepSeek；核对官方 Chat Completions、JSON Output、Thinking Mode 文档，默认使用 deepseek-flash，thinking disabled，json_object，非流式。
- BackendAdviceRepository 与无依赖 Node 本机代理保持 AdviceRepository 签名不变。代理 POST /api/v1/advice 仅向模型发送 scene 和天气白名单，不发送坐标/城市标识；模型仅校验通过后标 AI。
- AdviceWeather 及 DailyForecast 追加可空 sunshineHours/uvIndex；OpenMeteoGateway 取 sunshine_duration（秒转小时）与 uv_index_max。未知值不填默认天气。
- 客户端缓存按完整 AdviceInput（含城市、快照、场景、天气）区分，30 分钟；错误规则降级不缓存成 AI，取消继续抛出；服务器同请求合并，缓存与并发有界。
- server/.env 已创建且 git check-ignore 确认忽略；DEEPSEEK_API_KEY 为空，只检查是否配置，未输出密钥。本机健康检查返回 modelConfigured=false，不代表真实模型已联调。
- Debug 限定 localhost/127.0.0.1/10.0.2.2 明文 HTTP；Release 保持 HTTPS。adb reverse 已设置端口 8787。

## 2026-12-15 | TASK-20261215-002 | 验收补充

- 本机 DeepSeek 配置已真实验证有效，代理返回 source=AI；不以 health 的布尔状态替代真实调用验证。
- 模拟器此前天气失败原因是 DNS 解析（UnknownHost），不是 API 密钥或建议模块问题；指定 DNS 重启后设备真实天气与 AI 建议联调通过。
- 真实测试需显式 instrumentation 参数开启，默认跳过，避免常规测试产生供应商费用。

## 2026-12-16 | TASK-20261216-001

- PR #2 已在 GitHub 合并，合并提交 6ccea3c45cc135abc9c4c140954d416af400b981；新增 SQLite 本地数据与 Ktor 实景图片服务。
- 图片与 DeepSeek 代理共用 server/ 目录但分别使用 Gradle/JVM（8080）和 Node（8787），无需重构服务；分别保留 README.md 和 ADVICE_README.md。
- SQLite 原快照 codec 未编码本地新增日照和 UV 字段；补齐可空读写，缺少字段仍解析为 null，数据库格式无需升级。
- 底部导航切换必须清理 selectedDay，否则每日详情会残留；统一返回天气操作保留全部页面状态入口。

### 验收限制与证据

- 当前机器没有缓存 kotlin-gradle-plugin-2.3.21-gradle813.jar；图片服务器在线构建未完成下载，离线构建在配置阶段报 No cached version available。未修改队友依赖版本来绕过环境问题。
- Android 23 项单元测试、SQLite/建议模块 14 项有效设备测试、图片客户端异常响应 1 项设备测试、Node 3 项测试均通过。真实模型 2 项默认跳过，服务端图片链路本轮未验证。

## 2026-12-16 | TASK-20261216-002

- 只读检查当前模拟器 weather_app.db：cities=0、weather_cache=0、query_history=0。HomeScreen 对 !hasCities 正常显示添加城市，并非天气 UI 被删除。
- 原 InMemoryLocalStore 从空列表开始且进程退出不持久；PR #2 改为 SQLite 后没有默认城市或可迁移的旧内存数据。
- 按用户首页直接显示天气的预期，首次无城市初始化杭州并使用既有 Open-Meteo 链路；SharedPreferences 一次性标志确保用户主动删光城市后不再次自动添加。

### 首页实际验证

- 指定 DNS 重启后，既有 Open-Meteo 请求成功写入三类天气缓存并展示原天气首页。此次为当前设备 DNS 问题，未通过改接口、伪造天气或硬编码温度绕过。
- 启动城市持久化策略已通过真实 SQLite 测试；默认杭州只在没有首次启动标志且无已存城市时添加。

## 2026-12-16 | TASK-20261216-003

- 原 24 小时详情已具备 25 个对齐时点，但 RangeChips 使图表及列表根据 selectedRange 改为局部片段。用户要求单张整体趋势后，固定消费 allPoints 恢复完整曲线，并让表格显示相同完整集合。
- 温度曲线可点选/拖动与温度刻度均使用传入列表索引，因此保持现有图表实现，仅更改详情数据源，无需新增图表代码。

## 2026-12-16 | TASK-20261216-004

- TrendScreen 原实现的顶部标题和曲线固定，仅下方 LazyColumn 自行滚动。用户希望下方 24 小时预报窗口向下滚动查看。
- 将曲线、估算说明、预报标题和 25 个逐小时行放入同一个 LazyColumn；页面标题栏留在可视区。滚动时图表随内容上移，预报可继续向下浏览。

## 2026-12-16 | TASK-20261216-005

- 用户要求去除 DeepSeek 提供/仅供参考类小字及天气数据来源标签。首页更新时间、缓存状态/失败提示与建议交互独立展示，保留这些有操作价值的状态信息。
- 数据来源文字原有于主页 SourceFooter、每日详情尾部及智能建议卡片 sourceLabel；仅移除指定 attribution/disclaimer，不改模型或 API。

## 2026-12-16 | TASK-20261216-006

- 用户继续要求删除首页最下方的小字；该处为 SourceFooter 中的天气更新时间/缓存标记及曲线估算说明。移除这两类说明，保留刷新错误及临时操作提示。

## 2026-12-16 | TASK-20261216-007

- CityScreen 搜索添加动作由 WeatherAppState.addCity 在成功后 selectCity，因此添加会立即切换；用“添加并查看”明确这一行为，无需改变数据流。
- 城市卡片当前标题仅城市名，副标题无缓存时回退到 displayLabel（再次包含城市名），造成同一名称重复；统一用 displayLabel 作标题，副标题固定为天气摘要或“天气尚未加载”。

## 2026-12-16 | TASK-20261216-008

- 用户拒绝独立欢迎区，明确要求参考天气预报布局。改为紧凑标题/副标题、搜索输入、结果分组、已添加城市分组；小型 Canvas 城市线稿仅作为标题侧的辅助视觉。
- 搜索结果和保存城市卡沿用天气页白色圆角卡片/浅蓝当前状态，移除原始坐标与时区展示；搜索空态和没有已保存城市时使用紧凑文案/插画。

## 2026-12-16 | TASK-20261216-009

- App 现有邮箱模型仅为预留契约，未实现订阅 API、预报监控或 SMTP。按城市订阅由 Android 发送邮箱+城市引用到本地 Node 服务；服务持久化订阅并后台定时取天气。
- Open-Meteo forecast 返回天气代码、逐小时降水概率/雨量、风速、温度；自定义可解释阈值产生风险提示。Open-Meteo forecast 本身不是官方灾害警报通道，邮件将清楚说明非官方。
- QQ SMTP 凭据由 `QQ_SMTP_USER/QQ_SMTP_AUTH_CODE/QQ_SMTP_FROM` 提供；用户在对话中贴出的授权码不复制到仓库或本机配置，建议在 QQ 邮箱撤销并重新生成。
- 邮件发送依赖 Node 服务持续运行、SMTP 新凭据、接收人自行输入邮箱及网络可用；当前服务默认 loopback-only，正式公网使用需部署 HTTPS、身份认证和访问控制。
- 复测时发现启动轮询和新订阅同时持久化会产生文件写入竞争，已在 `weather-alerts.mjs` 中串行化持久化；Node 6 项测试、Pixel_5 上 Android 相关 4 项设备测试通过。
- 本机 `/health` 仍指向旧版代理且没有 `alertsConfigured`；未确认新的 SMTP 配置，也没有进行真实发信测试。

- 合并前代码审查修复：在途预报轮询会验证订阅对象仍有效；同一订阅更新原对象以延续风险去重状态；定时/启动轮询统一捕获并记录后台错误。追加并通过对应 Node 回归测试。
- 实景列表已有图片时，刷新失败现在仍显示错误提示。

- 2026-12-16：天气预警推送功能已按用户要求删除；旧 TASK-20261216-009 记录仅作为历史开发记录保留，不代表当前代码仍支持邮件预警。
