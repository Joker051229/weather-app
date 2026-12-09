# 晴时天气 App

Android 原生 Kotlin + Jetpack Compose 天气课程项目。天气首页参考 [FengYunWeather](https://github.com/wdsqjq/FengYunWeather) 的全屏场景构图，插画与天气图标使用 Compose Canvas 绘制。

## 运行

Android Studio 打开本目录，同步 Gradle 后运行 `app`。

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
```

APK：`app/build/outputs/apk/debug/app-debug.apk`。

## 页面代码

`app/src/main/java/com/example/weather_app/MainActivity.kt` 包含天气首页、城市添加/删除/切换、随天气变化的背景插画、24 小时温度详情页。

当前使用演示数据。后端接入时实现 `WeatherDataSource.getWeather(cityName)` 和 `searchCities(keyword)`，替换 `WeatherApp()` 中的 `DemoWeatherDataSource`。

`WeatherScreenData.hourlyForecast` 按时间升序包含当前至 +24 小时的 25 个点；每项为 `HourlyWeather(timeMillis, temperature)`，时间为 Unix 毫秒，温度为摄氏度。

## 协作

每人从最新 `main` 创建任务分支，用 `git add 文件路径` 选择自己的改动，提交并推送分支，再通过 Pull Request 合并。不要提交 `local.properties`、构建产物或密钥。本目录尚未初始化 Git；原目录的 Git 暂存区和历史没有迁入。
