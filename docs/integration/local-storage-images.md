# SQLite与实景共享交付说明

开发日期：2026-12-15；交付分支feature/sqlite-image-sharing。本地开发验证完成，源码及操作文档随该分支提交；未部署公网。

## 接入点

- `LocalStore`签名保持原样，由`data/local/SQLiteLocalStore.kt`实现；四张手机业务表、外键、事务、后台IO、Flow通知，生产装配已替换原内存实现。
- `ImageRepository`仍定义在`data/repo/AdviceRepository.kt`，未重复创建；`HttpImageRepository`实现上传/列表/详情；`ConfiguredImageRepository`按当前连接配置调用它。
- `AppGraph.production(context)`只装配实现；`AppContainer.initialize(applicationContext)`由Activity启动时调用，不保留Activity引用。
- 实景页是新增UI，城市输入来自原城市模块；本地数据页通过LocalStore展示历史、清理缓存/历史、重新查询，不直接执行SQL。
- 旧WeatherDataSource和HourlyWeather等签名、单位、25点约定保持不变；未开发队友负责的AI、QQ邮箱或出行规则。

## 运行

Android Studio打开此检出目录；中文路径下建议使用已创建的临时W:映射打开同一目录。当前机器JDK为`D:\Program Files\Android\Android Studio\jbr`，SDK为`C:\Users\LuJie\AppData\Local\Android\Sdk`；脚本优先使用JAVA_HOME/ANDROID_HOME，其他机器自行配置。

SQLite的初始化与操作详见[本地存储指南](sqlite-local-storage.md)。服务器构建和启动详见[服务器说明](../../server/README.md)。App的“实景→连接设置”填写本地或后续HTTPS服务器地址及维护者提供的令牌。手机天气数据库不远程共享；实景服务器拥有独立weather_server.db与图片目录。

本地数据库是首个schema v1，无历史发布版SQLite库需要迁移；未来升级应新增迁移与旧库测试，不允许破坏性重建。SRS中的邮箱设置摘要字段已预留，但邮箱功能本次不实现。QueryHistory公共模型没有conditionText，首版历史界面展示城市、温度、时间和来源。

## 验证证据

参见[SQLite验证](../verification/sqlite-validation.md)和[图片与整体验证](../verification/local-integration.md)。详细红/绿日志只留本地并由.gitignore排除；验证只对公开LocalStore、服务器HTTP、Android ImageRepository接口断言，不通过私有DAO或内部调用次数证明业务成功。

原项目单元测试发现两个既有问题：错误引用嵌套CanvasKind（实际是顶层枚举）及把夹具+1h的11°C写成10°C预期；本次只修正测试，未改天气业务逻辑。

## 后续服务器部署前需复验

实际HTTPS域名与证书、反向代理请求体限制、令牌与到期时间、持久磁盘及数据库/图片一致备份恢复、真实手机公网连接。尚未完成性能P95测量、多副本限流或生产故障演练；本地通过不表示已完成公网部署验收。
