# 本地SQLite与实景共享验证

日期：2026-12-15。检出基线f42e9eb67cfe95a84b675a040c94d2fe73e98497；本地分支feature/sqlite-image-sharing。

## 实际结果

| 检查 | 实际结果 | 测试边界 |
|---|---|---|
| 原有单元测试 | 17 tests，0 failures，0 errors | 原城市/趋势逻辑 |
| 服务器HTTP测试 | 16 tests，0 failures，0 errors | 真实Ktor、临时SQLite及图片目录、独立HTTP客户端 |
| Android API30仪器测试 | OK (15 tests) | 11项LocalStore＋4项ImageRepository |
| Debug构建 | assembleDebug通过 | app/build/outputs/apk/debug/app-debug.apk |
| Git差异检查 | git diff --check通过 | 源码与文档检查，运行数据及凭据不进入Git |

合计48项测试，不把构建失败、依赖错误或JUnit初始化问题算作TDD行为红灯。SQLite的逐项记录见[SQLite验证](sqlite-validation.md)。

## 图片模块红→绿记录

| 行为 | 先观察的失败 | 最小实现后的结果 |
|---|---|---|
| 上传后另一客户端可列出同城资源 | 路由404 | SQLite元数据和文件存储后通过 |
| 未授权上传 | 错误地201 | Bearer验证后401 |
| 伪PNG | 服务器500 | 解码失败转换422，不发布资源 |
| 幂等上传 | 同键生成不同ID | 同会话同键同请求返回同一资源 |
| 服务重启后读取详情和文件 | 详情404 | 持久化读取与签名内容路由后通过 |
| 分页不重不漏 | limit=1仍返回多条 | 稳定复合游标后通过 |
| 大小限制 | 超5MiB仍201 | 413拒绝 |
| 像素限制 | 超1600万像素仍201 | 预读尺寸后422拒绝 |
| 缩略图 | 返回原始640像素图 | 生成320×240独立图后通过 |
| 城市标识一致 | 非匹配ID仍201 | 坐标/时区/标识校验后400 |
| WebP | 真实WebP返回422 | 独立解码插件后201，统一重编码 |
| 会话上传限流 | 第11次仍201 | 第11次429，Retry-After=60 |
| 会话到期 | 24h后仍200 | 到期401 |
| 截断PNG | 图像头解析导致500 | 转为422可处理错误 |

签名URL篡改/15min到期、不同授权会话查看同城照片为额外回归，直接通过已有实现，未虚构对应红灯。

Android仓库首个测试以Unconfigured失败开始；实现后在API30发现readNBytes不可用，改为有界基础InputStream读取后通过。测试使用FileProvider的真实content URI，上传到运行中的本地Ktor服务，再由另一个Repository实例读取列表/详情；相同幂等键重试返回同ID。另验证401→Auth、404→NotFound。缺字段成功响应通过真实本机TCP测试对端提供`200 {}`，先因字段异常失败，再统一映射InvalidPayload后通过；没有Mock内部协作类。

## 手动端到端检查

1. API30模拟器启动应用，通过真实城市搜索选择“杭州·浙江·CN”，城市及当前选择写入手机SQLite。
2. 在实景页填写本机地址及隔离测试会话，设置可保存；令牌经Android Keystore加密并排除备份。
3. 系统图库选图后App仅显示待确认提示，没有自动上传；点击“确认上传到杭州”后，返回上传成功和同城列表。
4. 读取独立缩略图，点击可取详情；列表支持刷新和加载更多，错误状态可重试。
5. 强停重开后，城市仍恢复；本地数据页能展示真实Open-Meteo查询历史、来源与时间，并有缓存/历史清理入口。

验证图：[实景上传](image-upload-api30.png)、[图片详情](image-detail-api30.png)、[本地查询历史](local-data-api30.png)。截图中纯色图片是合成联调夹具，不代表真实天气实景。为系统图库登记夹具时产生的无效重复媒体记录已移除；这不属于产品错误或TDD红灯。

独立HTTP客户端及不同授权会话共享已验证；没有声称已经用两部实体手机或公网跨网验收。公开部署前仍需真机及网络环境复验。

## 重现命令

设置JAVA_HOME/ANDROID_HOME，使用ASCII检出路径或当前临时W:映射：

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --offline --no-configuration-cache
.\gradlew.bat -p server -PdependencyMirror=https://maven.aliyun.com/repository/central test installDist --offline --no-configuration-cache
.\scripts\start-image-server.ps1 -ContractTest
& "$env:ANDROID_HOME\platform-tools\adb.exe" reverse tcp:8080 tcp:8080
.\scripts\test-android.ps1 -CheckoutRoot W:\ -TestClass 'com.example.weather_app.SQLiteLocalStoreTest,com.example.weather_app.HttpImageRepositoryTest'
```

首次环境需要联网下载依赖，可去掉--offline。服务器启动端口若已占用，先用启动脚本-Stop停止本脚本管理的实例；不会停止无关服务。原始日志在docs/development-trace/*.log，仅供本机复核，已被Git忽略。

## 未进行的验证

公网部署、生产HTTPS证书/代理配置、两部实体手机跨网络、性能P95、磁盘满/物理损坏/断电恢复、多副本限流、未来版本数据库迁移。首版数据库schema v1，没有旧发布版SQLite库可迁移。本次未改AI、QQ邮件和出行规则的实现。

后续部署说明见[服务器README](../../server/README.md)；手机数据库留在手机，服务器迁移weather_server.db和整个images目录，不能只复制元数据数据库而漏掉图片。
