package com.example.weather_app.ui

/**
 * 进程级装配容器。
 *
 * 为什么不是 `remember { AppGraph.production() }`：`remember` 只活在一次 Composition 里，
 * 屏幕旋转会重建 Activity 并丢掉内存态 LocalStore，城市列表与缓存随之清空（FR-007）。
 * 放在 object 的懒加载单例里，配置变化时状态仍在；进程被杀后仍由 SQLite 实现负责恢复。
 */
object AppContainer {
    val graph: AppGraph by lazy { AppGraph.production() }
}
