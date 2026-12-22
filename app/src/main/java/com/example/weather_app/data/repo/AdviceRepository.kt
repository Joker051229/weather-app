package com.example.weather_app.data.repo

import com.example.weather_app.core.AppResult
import com.example.weather_app.model.AdviceBundle
import com.example.weather_app.model.AdviceInput
import com.example.weather_app.model.AdviceItem
import com.example.weather_app.model.AdviceScene

/**
 * ============================================================================
 * 队友接口 2：大模型智能生活建议（需求 6.6 API-020—022，FR-019—021）
 * ============================================================================
 * 责任人：大模型智能生活建议模块（后端代理 + 客户端 Repository）。
 *
 * 实现要求：
 * - 只消费校验后的天气快照字段（[AdviceInput] 白名单），不得新增天气事实；
 * - 相同 snapshotId 30 分钟内复用结果；
 * - 代理不可达时返回 source=RULE 的本地降级内容，绝不把 rule 标成 ai；
 * - 每类文本 ≤120 字，总文本 ≤600 字，超限按 InvalidPayload 处理。
 */
interface AdviceRepository {
    suspend fun getAdvice(input: AdviceInput): AppResult<AdviceBundle>

    suspend fun getClothingAdvice(input: AdviceInput): AppResult<AdviceItem>

    suspend fun getTravelAdvice(input: AdviceInput): AppResult<AdviceItem>
}

/** 由 [AdviceScene] 与快照拼装请求；实现方可按需扩展字段，但白名单之外不得新增。 */
fun AdviceInput.copyWithScene(scene: AdviceScene): AdviceInput = copy(scene = scene)
