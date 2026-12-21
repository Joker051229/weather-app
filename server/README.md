# 实景图片共享服务器

独立Ktor/JVM工程，不属于Android Gradle模块。本地先运行同一服务及真实SQLite/文件存储，之后可将分发包与服务器数据目录部署到其他机器。

技术：Ktor 3.6.2、独立Kotlin/JVM 2.3.21、JVM目标17、SQLite JDBC 3.51.1.0、ImageIO及WebP解码插件。Android工程仍使用原AGP/Kotlin/Wrapper，不作版本升级。Ktor版本依据[官方发布记录](https://ktor.io/docs/releases.html)和Maven POM核对；WebP上传后重新编码成PNG，不保留EXIF元数据。

## 本机运行

### 一条命令启动本地联调

准备好 Git、Android Studio JBR、Android SDK，启动 API 30 或更高版本模拟器。在仓库根目录配置 `JAVA_HOME` 后执行：

```powershell
.\scripts\start-local-preview.ps1
```

它会构建 debug APK 和图片服务、安装应用、启动本机服务、设置 adb 端口转发并打开应用。进入“实景”即可选图，无需手填地址或令牌。连接仅通过 ADB 写入调试应用的私有缓存，导入后删除临时文件，令牌由 Android Keystore 加密保存。服务继续只监听回环地址。发布版及实际跨设备共享仍需可访问的 HTTPS 服务器与会话凭证。

默认用 8080，可加 `-Port 8081`；多台设备连接时加 `-Serial emulator-5554` 指定目标。若使用临时英文盘符构建，从原检出目录调用脚本并加 `-CheckoutRoot W:\`。首次需要依赖下载，已缓存时可加 `-Offline`；如之前用镜像构建，加 `-DependencyMirror` 并传入同一镜像。再次运行会先停止同一检出目录管理的服务，保留服务器数据，生成并同步新令牌；不会终止无关进程。

### 分步启动或手动配置

准备 Git、Android Studio 自带的 JBR、Android SDK 及 API 30 或以上模拟器。使用仓库自带 Gradle Wrapper，无需另装 Gradle。以下命令在 Windows PowerShell 执行，JAVA_HOME 按实际安装位置修改：

```powershell
git clone https://github.com/Joker051229/weather-app.git
Set-Location weather-app
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
```

在仓库根目录构建并启动（首次需联网下载依赖）：

```powershell
.\gradlew.bat -p server test installDist
.\scripts\start-image-server.ps1
```

Windows中文路径可能使Gradle JVM测试无法加载类。推荐克隆到纯英文路径；已有中文路径可用临时ASCII盘符访问同一份文件。先执行 `subst` 并确认资源管理器中 W: 未被占用，随后运行 `subst W: "$PWD"`、`Set-Location W:\`，在 W 盘根运行构建命令。若 W: 已占用，另选空闲盘符。构建完成后，启动脚本可从原目录运行。

启动脚本只监听127.0.0.1:8080，生成随机本地令牌和持久签名密钥；令牌默认24小时有效。连接参数写入`.local/image-connection.json`，不会打印到日志或提交Git。首次运行若8080已占用，会拒绝启动，不会停止其他服务。停止本脚本管理的实例：

```powershell
.\scripts\start-image-server.ps1 -Stop
```

模拟器连接本机：

```powershell
& "$env:ANDROID_HOME\platform-tools\adb.exe" reverse tcp:8080 tcp:8080
```

Android Studio 打开仓库根目录，同步并运行 debug `app`；也可执行 `.\gradlew.bat :app:assembleDebug` 后使用 adb install 安装生成的 APK。App进入“实景→连接设置”，填写`http://127.0.0.1:8080`及连接文件中的令牌，再添加/选择城市、选择照片、确认上传。选图不会自动发送，失败重试保留原幂等键。访问令牌由Android Keystore加密，相关偏好已排除备份。

验收时确认上传成功、列表和详情可读，然后停止并重启服务；普通模式重启会生成新令牌，需在 App 更新配置，既有照片仍应可读取。默认令牌24小时后失效，遇401先检查连接参数及有效期。连接拒绝时检查服务进程、端口和 adb reverse；启动日志位于 `.local/image-server.stdout.log` 与 `.local/image-server.stderr.log`。

`-ContractTest`仅用于本机仪器测试：固定测试令牌`test-token`，独立数据目录`.local/http-contract-data`；禁止拿该测试模式向公网提供服务。当前会话如仍运行测试实例，先停止再启动普通实例，并在App更新令牌。

## HTTP契约

| 接口 | 请求 | 正常响应 |
|---|---|---|
| 自动会话 | POST /api/v1/guest-sessions，访客模式开启时可用。续期可附带原 Bearer 令牌 | 201 {token} |
| 上传 | POST /api/v1/images；Authorization:Bearer token；Idempotency-Key；multipart的cityRef/file/可选caption | 201 ImageResource |
| 同城列表 | GET /api/v1/cities/{URL编码cityId}/images?limit=20&cursor=…；相同Authorization | 200 {items,nextCursor} |
| 详情 | GET /api/v1/images/{id}；相同Authorization | 200 ImageResource |
| 图片/缩略图 | GET详情中返回的签名URL，无需再次附加会话令牌 | 图片文件；15min过期或签名变化返回403 |

cityRef使用id、provider、providerCityId、name、latitude、longitude、timezone及可选adminArea/countryCode；id必须等于provider:providerCityId。服务端验证标识一致、坐标范围和IANA时区；不另调用地理供应商验证该ID真实存在，正常客户端必须传入已有真实搜索候选。

实际图片解码校验，不以扩展名判断类型；支持JPEG/PNG/WebP，拒绝超过5MiB或1600万像素；原图重编码为PNG，生成最长边320像素的独立缩略图。客户端原图读取上限10MiB、上传前缩放最长边不超过2048并重新编码，超过5MiB拒绝上传。文件名随机生成，目录不作为公共静态目录。

同会话相同幂等键与相同请求返回同一资源，改变请求返回409；正常分页由created_at和image_id联合游标稳定排序；每个会话每分钟最多10次上传，超限429及Retry-After。当前为单实例内存限流，重启清空计数；多副本部署前需要共享限流状态。

错误体统一为`{error:{code,message,requestId,retryable}}`。常见码400 INVALID_CITY/INVALID_INPUT、401 UNAUTHORIZED、413 FILE_TOO_LARGE、415 UNSUPPORTED_IMAGE、422 INVALID_IMAGE、409 IDEMPOTENCY_CONFLICT、429 RATE_LIMITED、404 IMAGE_NOT_FOUND；新建会话或轮换令牌通过维护者更新环境并重启服务。

## 数据与部署边界

默认数据目录`server/data/`，包含weather_server.db和images/。手机的weather_app.db继续留在手机私有目录，负责离线天气，**不是**把手机数据库搬到服务器来代替本地存储。

服务器运行配置：

| 环境变量 | 用途 |
|---|---|
| IMAGE_DATA_DIR | 持久数据根目录，必须可写；数据库与图片需一起备份 |
| IMAGE_TOKENS | 允许的演示会话令牌，多个用逗号分隔；不写入代码 |
| IMAGE_SIGNING_SECRET | 至少32字符，部署时生成并妥善保存；不提交Git |
| IMAGE_TOKEN_EXPIRES_AT | 会话全局到期Unix毫秒；未设置时为服务启动后24小时 |
| IMAGE_ALLOW_GUESTS | 默认关闭。设为 true 后允许 App 自动申请 24 小时访客会话，图片目录上限为 2 GiB |
| PORT | 默认8080 |
| IMAGE_BIND_HOST | 默认127.0.0.1，部署时按反向代理拓扑决定 |
| IMAGE_PUBLIC_BASE_URL | 客户端可访问的根地址，生产设为实际HTTPS域名；影响返回图片URL |

构建后发布`server/build/install/weather-image-server/`，服务器准备JDK17或更新兼容JDK，执行bin/weather-image-server（Windows用.bat）。通过受保护的环境配置设置凭据和绝对数据路径。HTTPS交由反向代理，限制请求体约6MiB；应用发布版不允许普通HTTP，本地HTTP例外只在debug且只限回环/模拟器宿主地址。

公网免配置版需在服务器开启访客模式，并用以下参数构建 App。服务器的 `IMAGE_PUBLIC_BASE_URL` 设为同一个 HTTPS 根地址。

```powershell
.\gradlew.bat :app:assembleDebug '-PIMAGE_SERVICE_URL=https://images.example.org'
```

指定公网地址后，App 打开实景页时自动申请并加密保存会话。会话到期后续期，原上传重试继续使用同一个幂等身份。访客模式面向可访问该 HTTPS 服务的用户。反向代理应对会话申请和上传按 IP 限流，Ktor 的内部端口可保持仅监听回环地址。

迁移已有本地服务器数据时，停止源服务或使用 SQLite 一致性备份，复制 weather_server.db 与整个 images/。配置 IMAGE_DATA_DIR 后，再验证同一资源 ID 的列表、详情和图片可读。当前存储与限流按单实例部署设计。

Git 只提交源码、测试、无数据的 schema 和验证记录；运行产生的数据库、上传图片、令牌、签名密钥、日志、构建产物和 local.properties 均不属于交付源码，不要强制加入版本库。

## 测试

服务器测试只通过真实HTTP观察结果，使用真实临时SQLite/目录；包括上传、未授权、非法城市、伪/截断图片、大小与像素边界、WebP、缩略图、重复上传、游标、重启读取、签名到期及会话到期。

```powershell
.\gradlew.bat -p server test
.\scripts\start-image-server.ps1 -ContractTest
.\scripts\test-android.ps1 -TestClass com.example.weather_app.HttpImageRepositoryTest
.\scripts\start-image-server.ps1 -Stop
```

网络受限时可临时传入`-PdependencyMirror=https://maven.aliyun.com/repository/central`；默认仍为Maven Central。本轮用镜像续传的编译器已与Maven官方校验值比对，临时下载文件由Git忽略。

智能生活建议代理是另一个 Node 服务（默认 8787 端口），配置见 [ADVICE_README.md](ADVICE_README.md)。实景图片服务默认 8080 端口，可同时运行。
