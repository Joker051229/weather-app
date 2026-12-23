package com.example.weather_app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.example.weather_app.ui.AppContainer
import com.example.weather_app.ui.WeatherApp

/**
 * Android 系统启动入口。
 * 初始化应用依赖后交给 WeatherApp 显示页面；各大功能集中在 feature 文件夹，页面导航与依赖装配在 ui/WeatherApp.kt。
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppContainer.initialize(applicationContext)
        window.statusBarColor = android.graphics.Color.rgb(19, 136, 215)
        setContent { WeatherApp() }
    }
}
