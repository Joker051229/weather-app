# SQLite本地验证记录

日期：2026-12-15。设备：Pixel_5模拟器，Android 11 / API 30。
代码分支：feature/sqlite-image-sharing，起点f42e9eb67cfe95a84b675a040c94d2fe73e98497。

## 已观察到的红→绿过程

| 行为 | 首次实际结果 | 修改后 |
|---|---|---|
| 保存城市与当前选择后关闭重开 | 预期杭州列表，实际空列表 | 真实SQLite读写后通过 |
| 删除当前城市并回落首城 | 原SQLite记录未被删除 | 删除及选择修正事务后通过 |
| 天气快照及历史关闭重开 | 缓存为null | 版本化JSON及SQLite缓存/历史后通过 |
| 30min / 24h缓存边界 | 过期仍被标Fresh | 时间边界和回拨保护后通过 |
| 同城10min历史合并 | 出现两条历史 | 事务合并后通过 |
| 分开清理缓存和历史 | SQLite缓存仍在 | 明确清理对应表后通过 |
| 舒适温度设置重开恢复及无效输入保护 | 恢复默认而不是已保存设置 | 设置持久化及校验后通过 |
| 最多100条/30天历史 | 过旧历史仍可返回 | 保留与清理策略后通过 |
| 重复城市不覆盖并返回Duplicate | 返回Storage | 唯一约束错误映射后通过 |
| 非有限天气数值不写入缓存/历史 | JSON异常直接抛出 | 事务回滚并返回InvalidPayload后通过 |

未知城市保存快照的事务回滚测试直接通过已有外键及事务实现，作为额外回归保留，未虚构红灯。
最终SQLite测试：11项通过；与4项图片仓库测试一起执行时为OK (15 tests)。JUnit返回类型初始化错误和Gradle依赖/中文路径错误均未算作行为红灯。

## 原有单元测试

修正原HourlyAlignerTest中两个WeatherCodes.CanvasKind错误引用（枚举实际为同包顶层类型），以及原夹具+1h应为11°C却断言10°C的问题；没有改动天气对齐业务逻辑。
中文工作区下Gradle JVM测试出现ClassNotFoundException；临时映射ASCII盘符W:后，17项原有单元测试全部通过。原AGP、Kotlin、Gradle版本保持不变。

## 真实应用检查

已把SQLite接入AppGraph.production，MainActivity只初始化applicationContext容器，不添加网络或SQL。
已在API30模拟器安装并启动应用；空库正常显示添加城市入口。通过调试应用实际数据库导出[建表及索引](client-schema.sql)，并检查[启动截图](sqlite-app-api30.png)。
手机数据库weather_app.db保留在应用私有目录，不上传服务器。当前是首个SQLite schema v1，没有旧发布版SQLite库可迁移；未来升级必须补Migration和旧库恢复测试，不允许破坏性重建丢用户城市。

## 重现

在Windows PowerShell中，配置JAVA_HOME为Android Studio JBR、ANDROID_HOME为Android SDK，启动API30模拟器后运行：

```powershell
.\scripts\test-android.ps1
```

脚本只在构建命令传入android.overridePathCheck，避免修改全局构建配置；仪器测试在设备运行。JVM单元测试建议在ASCII目录或临时subst盘符执行。

本记录仅描述SQLite及已运行的原测试，不代表图片模块或服务器部署已验收。各周期原始日志只保留本地，已由.gitignore排除。
