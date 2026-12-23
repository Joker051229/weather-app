package com.example.weather_app.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp

/**
 * 天气小图标：根据天气文字绘制太阳、云、雨滴或雪花。
 * Canvas 使用相对尺寸绘制，首页、城市列表和预报页面可以复用。
 */
@Composable
internal fun WeatherGlyph(condition: String, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        // 数据缺失时显示中性符号，避免把未知天气画成晴天。
        if (condition.isBlank() || condition.contains("未知")) {
            drawLine(tint.copy(alpha = .5f), androidx.compose.ui.geometry.Offset(size.width * .3f, size.height * .5f), androidx.compose.ui.geometry.Offset(size.width * .7f, size.height * .5f), 2.dp.toPx())
            return@Canvas
        }
        val center = androidx.compose.ui.geometry.Offset(size.width * .5f, size.height * .42f)
        val radius = size.minDimension * .17f
        val isRain = condition.contains("雨")
        val isSnow = condition.contains("雪")
        val isCloudy = condition.contains("云") || condition.contains("阴") || isRain || isSnow
        val sunColor = if (isRain || isSnow) tint else Color(0xFFF6C95D)
        if (!isCloudy || condition.contains("晴")) {
            drawCircle(sunColor, radius = radius, center = center)
            repeat(8) { index ->
                val angle = Math.toRadians(index * 45.0)
                val dx = kotlin.math.cos(angle).toFloat()
                val dy = kotlin.math.sin(angle).toFloat()
                drawLine(sunColor, androidx.compose.ui.geometry.Offset(center.x + dx * radius * 1.45f, center.y + dy * radius * 1.45f), androidx.compose.ui.geometry.Offset(center.x + dx * radius * 1.95f, center.y + dy * radius * 1.95f), 1.5.dp.toPx())
            }
        }
        if (isCloudy) {
            val cloud = Path().apply {
                moveTo(size.width * .22f, size.height * .71f)
                cubicTo(size.width * .12f, size.height * .71f, size.width * .13f, size.height * .50f, size.width * .32f, size.height * .51f)
                cubicTo(size.width * .36f, size.height * .30f, size.width * .68f, size.height * .33f, size.width * .70f, size.height * .53f)
                cubicTo(size.width * .92f, size.height * .48f, size.width * .96f, size.height * .72f, size.width * .77f, size.height * .73f)
                close()
            }
            // 浅色卡片上使用蓝灰填充和细轮廓，让阴雨图标保持清晰。
            drawPath(cloud, tint.copy(alpha = .23f))
            drawPath(cloud, tint.copy(alpha = .55f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            if (isRain) repeat(3) { index ->
                val x = size.width * (.35f + index * .15f)
                drawLine(tint, androidx.compose.ui.geometry.Offset(x, size.height * .77f), androidx.compose.ui.geometry.Offset(x - 2.dp.toPx(), size.height * .9f), 1.5.dp.toPx())
            }
            if (isSnow) repeat(3) { index ->
                val x = size.width * (.35f + index * .15f)
                drawCircle(tint, radius = 1.5.dp.toPx(), center = androidx.compose.ui.geometry.Offset(x, size.height * (.8f + index * .04f)))
            }
        }
    }
}
