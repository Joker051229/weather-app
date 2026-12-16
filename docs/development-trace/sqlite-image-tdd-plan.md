# SQLite与实景图片共享：本地开发及TDD记录

日期：2026-12-15。仓库：https://github.com/Joker051229/weather-app 。
本地分支：feature/sqlite-image-sharing；起点：f42e9eb67cfe95a84b675a040c94d2fe73e98497。
需求依据：工作区docs/城市天气查询系统软件需求规格说明书.md（V1.1）。

## 开发范围

本阶段实现用户负责的FR-011—016：手机SQLite本地存储、服务器图片存储/共享、Android上传与浏览。保留WeatherDataSource、现有公共模型及LocalStore/ImageRepository对接接口。不开发AI、QQ邮箱或出行窗口规则。先在本机运行验证；验证完成后按用户新增要求，将源码、测试、操作文档提交至GitHub功能分支，不部署公网服务器。

代码已预留LocalStore与ImageRepository；后者实际定义在data/repo/AdviceRepository.kt，不是交接文档提及的独立ImageRepository.kt。遵循实际符号，不重复声明。未发现仓库AGENTS.md、GLOSSARY.md或ADR文件；已读docs/architecture/architecture.md及docs/integration/team-contracts.md。

## 已确认的测试边界

用户于2026-12-15回复“确定”，确认以下三个边界。实现按一个行为测试→真实失败→最小实现→同一测试通过推进；已实现行为的额外回归测试如直接通过，不虚构红灯。

| 边界 | 验证行为 | 不覆盖 |
|---|---|---|
| LocalStore公共接口＋真实SQLite文件 | 增删城市和当前选择事务；关闭重开恢复；缓存TTL/24h边界；历史10min合并与100条/30天保留；清理不删城市；Flow更新；受支持版本升级保留用户数据 | 不用私有DAO调用次数或裸SQL旁路断言证明业务成功；不验证第三方天气API |
| 图片服务器HTTP接口＋真实临时SQLite/文件目录 | POST上传、同城分页GET、详情GET、图片内容读取；重启可读；未授权/超限/伪类型拒绝；幂等及游标；签名URL到期 | 不保证公网域名/TLS/云盘配置；不测试QQ/AI；不声称本机测试等于生产部署 |
| Android ImageRepository对真实本地服务器 | 内容URI上传、HTTP返回与错误映射、同城列表和详情、失败重试复用幂等键；独立客户端读取同一资源 | 不模拟内部协作对象；系统选择器交互与视觉布局另做设备手动联调 |

运行现有测试与构建是基线核验，不等于上述新增测试边界已确认。首个开发切片建议：通过LocalStore保存城市，关闭数据库并重新打开后，仍能读取城市和当前选择。一次仅一个失败测试，再最小实现使之通过；随后继续下一个行为。

## 本地与后续部署边界

手机weather_app.db留在Android应用私有目录，承担离线功能，不搬到远端替代本地库。服务器另有weather_server.db和独立图片目录，路径/端口/会话令牌由运行配置提供，便于用户后续部署。服务器按SRS采用Ktor/JVM独立工程的方案，具体依赖先核验兼容性；本地联调用回环地址/模拟器宿主机地址，调试明文例外仅允许本地开发，不放宽发布版TLS。

## 环境与基线记录

Git直连出现DNS/连接重置；使用Windows已启用的127.0.0.1:7890代理成功克隆，未修改全局Git代理。Android Studio JBR可用（25.0.2），SDK包含android-30及android-37.0。初次ADB在受限环境启动失败，设备测试状态待复核，不能称已完成。

原项目首次离线构建在配置阶段失败：缓存未能解析AGP9.3.3；现已按原版本补齐依赖并恢复构建。中文路径下JVM测试需ASCII映射，仪器测试在API30设备运行；详细处理见验证文档。Android版本、AGP和Wrapper没有升级或降级。

## 最终交付

已实现SQLiteLocalStore并替换正式装配中的内存实现；已实现独立Ktor图片服务器、Android HttpImageRepository、实景分享页面、本地历史/清理页面及本地启动脚本。共48项检查通过：17项原有单元测试、16项服务器HTTP测试、15项API30仪器测试。Debug APK已生成。

真实杭州搜索、选图后确认上传、本机共享展示、强停重开恢复和历史页面均已手动核对。状态与边界详见docs/verification/local-integration.md。运行验证在本地完成；GitHub交付只包含源码、测试、schema、文档和合成夹具截图，不包含数据库、用户图片、密钥或构建产物。已确认边界内的主要切片均记录真实红→绿；已实现行为直接通过的额外回归未虚构红灯。
