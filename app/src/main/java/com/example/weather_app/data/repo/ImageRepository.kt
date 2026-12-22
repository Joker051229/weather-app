package com.example.weather_app.data.repo

import com.example.weather_app.core.AppError
import com.example.weather_app.core.AppResult
import com.example.weather_app.model.ImagePage
import com.example.weather_app.model.ImageResource
import com.example.weather_app.model.UploadImage
import com.example.weather_app.model.CityRef

/**
 * ============================================================================
 * 队友接口 1：服务器图片共享（需求 6.5 API-017—019，FR-014—016）
 * ============================================================================
 * 责任人：服务器端与实景图片共享模块。
 *
 * 实现要求：
 * - 按 6.5 的 HTTP 契约实现本接口（multipart 上传 + 幂等键、同城分页、详情）；
 * - 只消费 [CityRef]，不维护天气数据；
 * - 401 映射 Auth、413 映射 Unavailable(caption 提示改为「图片过大」)、429 映射 RateLimited；
 * - 图片展示库（如 Coil）版本需与现有 Compose 版本一起核验后再引入。
 *
 * 交付后只需把 [UnconfiguredImageRepository] 换成实现类，UI 无需改动。
 */
interface ImageRepository {
    suspend fun uploadImage(city: CityRef, image: UploadImage, idempotencyKey: String): AppResult<ImageResource>

    suspend fun listImages(cityId: String, cursor: String? = null, limit: Int = 20): AppResult<ImagePage>

    suspend fun getImageDetail(imageId: String): AppResult<ImageResource>
}

/** 占位实现：能力未接入时所有调用返回 Unavailable，UI 显示「图片共享功能待接入」。 */
class UnconfiguredImageRepository : ImageRepository {
    override suspend fun uploadImage(city: CityRef, image: UploadImage, idempotencyKey: String): AppResult<ImageResource> =
        AppResult.Failure(AppError.Unavailable, "图片服务器尚未配置")

    override suspend fun listImages(cityId: String, cursor: String?, limit: Int): AppResult<ImagePage> =
        AppResult.Failure(AppError.Unavailable, "图片服务器尚未配置")

    override suspend fun getImageDetail(imageId: String): AppResult<ImageResource> =
        AppResult.Failure(AppError.Unavailable, "图片服务器尚未配置")
}
