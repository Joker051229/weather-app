# SQLite 本地存储使用与验证

## 初始化和运行

SQLite 是 Android 自带的嵌入式数据库，不需要在电脑或服务器安装数据库服务。克隆并运行 App 后，第一次调用本地存储时，由 `SQLiteOpenHelper` 自动创建 schema v1 和初始设置。无需手工执行 SQL 导入。

在 Android Studio 打开仓库根目录，配置 Android SDK、使用自带 JBR，同步后启动 API 30 或以上模拟器并运行 debug `app`。首次构建需要联网下载依赖；建议使用纯英文检出路径，中文路径的临时盘符处理见[服务器说明](../../server/README.md)。

也可在配置 `JAVA_HOME`、`ANDROID_HOME` 后执行：

```powershell
.\gradlew.bat :app:assembleDebug
& "$env:ANDROID_HOME\platform-tools\adb.exe" install -r app/build/outputs/apk/debug/app-debug.apk
```

数据库文件为设备私有目录 `/data/user/0/com.example.weather_app/databases/weather_app.db`。它属于每台手机的本地数据，卸载应用或清除应用数据会删除；覆盖安装通常保留。它与实景服务器的数据库各自独立。

## 表与接入代码

| 表 | 保存内容 |
|---|---|
| cities | 城市唯一身份、行政区、经纬度、时区和排序 |
| user_settings | 当前城市、舒适温度及预留的邮箱设置摘要 |
| weather_cache | 当前、小时、每日天气 JSON，来源及有效期 |
| query_history | 查询时间、城市快照、温度和来源 |

完整结构见[实际导出的 schema](../verification/client-schema.sql)，仅供检查结构；运行时以 `SQLiteLocalStore` 的建表代码为准。邮箱相关字段预留，不代表本次已实现 QQ 邮箱绑定或消息推送。

- [SQLiteLocalStore](../../app/src/main/java/com/example/weather_app/data/local/SQLiteLocalStore.kt) 实现原 `LocalStore` 接口，使用事务、外键和后台 IO。
- [WeatherJson](../../app/src/main/java/com/example/weather_app/data/local/WeatherJson.kt) 负责缓存的版本化序列化。
- [AppGraph](../../app/src/main/java/com/example/weather_app/ui/AppGraph.kt) 的 `production(context)` 装配持久化实现；`AppContainer` 持有 applicationContext。
- UI 和业务层通过 `LocalStore` 访问，不直接操作 SQL。后续模块沿用该接口即可。

当前天气缓存按30分钟新鲜度和24小时离线可用边界判断，拒绝时钟回拨造成的错误命中。历史同城10分钟内合并，最多保留100条且不超过30天；删除城市仍保留历史城市快照。缓存和历史可以分别清理。

## 手动检查与查看数据库

1. 在 App 搜索并添加城市，选择后查询一次天气。
2. 打开“本地数据”，确认查询历史包含城市、温度、时间和来源。
3. 强停并重启 App，确认城市与当前选择恢复；在缓存有效期内断网重开，检查缓存结果和来源提示。
4. 分别使用清理缓存、清理历史按钮并确认，检查两者独立生效。

调试时可在 Android Studio 的 App Inspection → Database Inspector 选择运行中的 `com.example.weather_app`，查看四张业务表。仅查看不要手工改动日常数据。命令行也可检查文件是否存在：

```powershell
& "$env:ANDROID_HOME\platform-tools\adb.exe" shell run-as com.example.weather_app ls -l databases
```

不要把真实 `weather_app.db` 或用户查询数据提交到 GitHub。升级数据库版本时需要编写迁移并验证旧库，本版尚无旧发布版 SQLite 需要迁移，未使用破坏性重建。

## 自动化验证

启动模拟器，先联网构建测试 APK 以下载依赖，然后运行 SQLite 的11项仪器测试。测试使用真实临时 SQLite 文件，与日常 App 数据隔离：

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest
.\scripts\test-android.ps1 -TestClass com.example.weather_app.SQLiteLocalStoreTest
```

脚本安装两个 APK 并检查设备输出 `OK (11 tests)`，失败返回非零。脚本构建步骤使用 offline，首次依赖准备由上一条命令完成。使用临时 W: 映射时，加 `-CheckoutRoot W:\`。

覆盖重开恢复、当前城市回落、缓存时效、历史合并及保留、独立清理、设置恢复、事务回滚、重复城市和非法数值。完整证据见[SQLite 验证记录](../verification/sqlite-validation.md)，实景联调见[整体验证](../verification/local-integration.md)。
