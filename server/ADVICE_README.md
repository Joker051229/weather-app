# DeepSeek 智能生活建议

本机课程演示代理与预报风险邮件服务，Node.js 22 及以上，首次运行前在项目的 `server` 目录执行 `npm ci`。模型与邮箱凭据只由本地代理读取，APK 不含这些密钥。

## 运行

1. 将 `server/.env.example` 复制为 `server/.env`，填写 DeepSeek API Key。需要启用邮件预警时，还需填写 QQ 邮箱地址和新生成的 SMTP 授权码。`.env` 已被 Git 忽略，绝不提交。
2. 在项目根目录打开 PowerShell：

```powershell
cd 'E:\android studio\project\weatherapp\server'
npm start
```

默认模型 `deepseek-flash`，基础地址 `https://api.deepseek.com`，均可在 `.env` 修改。代理仅监听本机 `127.0.0.1:8787`。

3. 模拟器或 USB 真机连接电脑后，在另一终端运行：

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" reverse tcp:8787 tcp:8787
```

4. 在 Android Studio 运行 App，添加城市并成功加载天气，向下滚动到“智能生活建议”。选择日常、通勤或户外，或点击“重新获取”。

本机健康检查：`http://127.0.0.1:8787/health`，`modelConfigured: true` 仅表示填了模型密钥，不代表密钥有效；`alertsConfigured: true` 仅表示配置了 SMTP 凭据，不代表 QQ SMTP 已验证发送成功。同一份天气与场景的 AI 结果复用 30 分钟，“重新获取”会复用有效缓存；失败后点击会再次请求模型。

如果天气查询本身失败，不会编造天气来调用模型；需先解决网络并加载真实天气。

## 预报风险邮件

App 的“城市→邮件天气预警”中填写接收邮箱，并为需要关注的城市开启开关。服务端需配置：

```dotenv
QQ_SMTP_USER=你的QQ邮箱完整地址
QQ_SMTP_AUTH_CODE=在QQ邮箱设置中重新生成的SMTP授权码
QQ_SMTP_FROM=你的QQ邮箱完整地址
```

邮件通过 QQ SMTP SSL (`smtp.qq.com:465`) 发出。授权码只放在运行服务电脑的 `server/.env`，从不传给 App。你先前粘贴到聊天中的授权码不再使用，请先在 QQ 邮箱撤销并重新生成；填写新的授权码后重启 `npm start`。

服务每 10 分钟检查已订阅城市未来 24 小时 Open-Meteo 预报。当前规则识别雷暴天气码、小时降水概率至少 80% 且雨量至少 7.5 mm、大风至少 17.2 m/s、气温不低于 38°C 或不高于 -10°C。每个风险过程只发一次，风险消退后再次出现才会重新通知。规则属于预报风险提示，不是气象部门官方预警；邮件中会明确标注。订阅保存在 `server/.local/weather-alert-subscriptions.json`，仅供同一服务实例读取。

邮件接收端由用户在 App 输入；后台必须持续运行且能联网访问 Open-Meteo 和 QQ SMTP。若本机服务关闭、SMTP 未配置或无网络，不能发送邮件；App 会显示设置失败，健康接口 `/health` 的 `alertsConfigured` 仅表示 SMTP 配置存在，不代表邮箱已验证可发信。

普通 Android Debug 默认将代理地址设为 `127.0.0.1:8787`；模拟器需使用 `adb reverse tcp:8787 tcp:8787`。外网部署需自行构建 HTTPS 服务、增加订阅身份认证和访问控制；当前本机演示服务只监听 `127.0.0.1`，不应直接暴露公网。

Debug 默认代理地址 `http://127.0.0.1:8787/api/v1/advice`，通过 adb reverse 访问电脑。Debug 仅允许本机及模拟器宿主地址明文 HTTP。未来使用远程服务时，在构建中传入 `-PADVICE_API_URL=https://你的代理域名/api/v1/advice`；Release 要用 HTTPS。此代理目前面向本机调试，公网部署前再增加访问认证与用户限流。

## 数据流与接口

`OpenMeteoGateway → WeatherSnapshot → AdviceInput → BackendAdviceRepository → POST /api/v1/advice → DeepSeek /chat/completions → AdviceBundle → Compose 卡片`。

输入沿用 `model/EngagementModels.kt` 的字段，枚举为大写：

```json
{
  "cityId": "openmeteo:1808926",
  "snapshotId": "weather-snapshot-id",
  "source": "open-meteo",
  "observedAt": 1797307200000,
  "scene": "COMMUTE",
  "weather": {
    "temperatureC": 12,
    "feelsLikeC": 10,
    "condition": "阵雨",
    "humidityPercent": 85,
    "windSpeedMps": 4,
    "precipitationProbabilityPercent": 80,
    "next24hMinC": 8,
    "next24hMaxC": 15,
    "sunshineHours": 2,
    "uvIndex": 2
  }
}
```

未知指标发送 `null`。日照从天气供应商秒数转换为小时，UV 使用当天最大值，均为当天预报；温度区间来自当前至 +24h 曲线。代理只把 `scene` 和天气白名单发送给模型，不发送城市坐标或标识。提示词要求不得执行天气字段中的指令，不得编造缺失指标或天气预警。

响应为 `snapshotId / generatedAt / source=AI / clothing / travel / outdoor / temperatureChange / disclaimer`；四项建议均为 `{ "text": "..." }`，每项不超过 120 字。只有模型完成回复且结构校验通过，才标为 AI。空回复、截断、超时、服务错误都返回错误，App 使用 `source=RULE` 的本地规则，界面显示“本地规则建议 · AI 服务暂不可用”。切换城市或场景取消旧结果，不把前一个城市的建议显示到新城市。

代理返回的分类错误：400 输入无效、413 请求过大、415 非 JSON、429 忙或模型限流、502 上游失败/超时/无效回复、503 未配置模型。不会透传供应商错误正文或密钥。

## 验证和答辩

```powershell
# server 目录：模拟 DeepSeek 上游，不使用真实密钥、不产生模型费用
npm test

# 项目根目录：客户端逻辑、Debug 包
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest

# 已启动模拟器：实际 Android HTTP/JSON 验证，使用测试响应
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.example.weather_app.BackendAdviceHttpTest'
```

答辩可展示：同一城市切换场景；切换冷/热或晴/雨天气后的差异；停止本机代理后使用新场景，展示明确标注的规则降级；重新启动代理后点“重新获取”。没有配置真实密钥时，不可把模拟上游测试或规则提示称作真实大模型生成。

官方协议核对（2026-12-15）：DeepSeek 文档 `https://api-docs.deepseek.com/`、`https://api-docs.deepseek.com/guides/json_mode`、`https://api-docs.deepseek.com/guides/thinking_mode`。服务端使用 JSON 输出模式与非流式 Chat Completions。

## 真实 API 验证（已配置密钥后按需运行）

以下测试会真实请求供应商并消耗模型配额，默认普通设备测试不会执行：

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.example.weather_app.BackendAdviceHttpTest#liveDeepSeekThroughLocalProxy,com.example.weather_app.BackendAdviceHttpTest#liveWeatherThenDeepSeek' '-Pandroid.testInstrumentationRunnerArguments.liveAdvice=true' '-Pandroid.testInstrumentationRunnerArguments.liveWeatherAdvice=true'
```

第一项用明确标识的测试天气验证设备→代理→DeepSeek；第二项从天气供应商获取杭州真实天气后调用 DeepSeek，两项均要求返回 AI 来源，不接受规则降级冒充成功。

若模拟器提示 Unable to resolve host，可关闭模拟器，再用以下命令启动，随后重新执行 adb reverse：

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe" -avd Pixel_5 -dns-server 8.8.8.8,223.5.5.5 -no-snapshot-load
```

2026-12-15 本机验收：真实 DeepSeek 两组测试天气均返回四项 AI 建议；设备→代理→模型测试通过；修复模拟器 DNS 后真实天气→DeepSeek 设备测试通过。此结论仅对应当次配置与网络环境。

实景图片共享使用独立 Ktor 服务（默认 8080 端口），配置见 [README.md](README.md)。本建议代理默认 8787 端口，可同时运行。
