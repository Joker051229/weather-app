package com.example.weather_app.core

/**
 * 公共错误枚举（对应需求 6.8）。HTTP 码到本枚举的映射集中在数据实现层。
 */
enum class AppError(val defaultMessage: String) {
    InvalidInput("输入不合法"),
    InvalidCity("城市信息不可用"),
    AmbiguousCity("存在同名城市，请从候选里选择"),
    Duplicate("该城市已在列表中"),
    LimitReached("城市数量已达上限"),
    Network("网络不可用"),
    Timeout("请求超时"),
    Auth("服务未授权或凭据失效"),
    RateLimited("请求过于频繁，请稍后重试"),
    InvalidPayload("服务返回的数据无法解析"),
    CoverageMissing("该时段预报覆盖不足"),
    InvalidRange("时间区间不合法"),
    Storage("本地存储操作失败"),
    NotFound("资源不存在"),
    Unavailable("该能力尚未接入"),
    ;

    companion object {
        val retryableSet: Set<AppError> = setOf(Network, Timeout, RateLimited, Unavailable)
    }
}
