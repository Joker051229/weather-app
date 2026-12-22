package com.example.weather_app.model

/** 实景分享模型：分别描述待上传图片、服务器图片资源和游标分页结果。 */
data class UploadImage(
    val uri: String,
    val mimeType: String,
    val sizeBytes: Long,
)

data class ImageResource(
    val id: String,
    val cityId: String,
    val caption: String? = null,
    val thumbnailUrl: String? = null,
    val imageUrl: String? = null,
    val urlExpiresAt: Long = 0L,
    val createdAt: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val mimeType: String = "image/jpeg",
    val sizeBytes: Long = 0L,
)

data class ImagePage(
    val items: List<ImageResource> = emptyList(),
    val nextCursor: String? = null,
)
