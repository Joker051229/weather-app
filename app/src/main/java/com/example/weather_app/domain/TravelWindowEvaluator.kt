package com.example.weather_app.domain

import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import com.example.weather_app.model.HourlyDetail
import com.example.weather_app.model.TravelWindow
import com.example.weather_app.model.UserPreferences

/**
 * ============================================================================
 * 队友接口 3：创新项「出行天气窗口」（需求 FR-017 / FR-018 / API-024）
 * ============================================================================
 * 责任人：创新性功能模块。
 *
 * 纯本地规则，不联网、不调用大模型，与大模型建议模块分工明确：
 * - 输入只读校验后的逐小时数据与用户偏好；
 * - 输出区间 [start, end)，至少 2 小时；数据缺失的时段不得推荐；
 * - 同一 ruleVersion 的规则变动要在 PR 说明，因为服务端邮件通知会复用同一规则版本。
 *
 * 实现类放在 domain/ 下并在 AppGraph 中替换 [UnavailableTravelWindowEvaluator]。
 */
interface TravelWindowEvaluator {
    val ruleVersion: String

    fun evaluate(
        hours: List<HourlyDetail>,
        preferences: UserPreferences,
        nowMillis: Long,
    ): AppResult<List<TravelWindow>>
}

/** 占位实现：创新模块交付前 UI 显示「出行窗口待接入」。 */
class UnavailableTravelWindowEvaluator : TravelWindowEvaluator {
    override val ruleVersion: String = "travel-window-v1"

    override fun evaluate(
        hours: List<HourlyDetail>,
        preferences: UserPreferences,
        nowMillis: Long,
    ): AppResult<List<TravelWindow>> =
        AppResult.Failure(AppError.Unavailable, "出行窗口规则尚未实现")
}
