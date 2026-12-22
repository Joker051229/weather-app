package com.example.weather_app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.unit.dp

/**
 * 首页天气插画：按晴、阴、雨、雪和雷雨切换背景配色与绘制元素。
 * 这是一层纯 Canvas 装饰，数据来自实时天气，不单独访问接口。
 */
@Composable
internal fun WeatherLandscape(condition: String, isDay: Boolean?, modifier: Modifier = Modifier) {
    // 先判断天气类型，再选择天空渐变、云层和降水元素。
    val isRain = condition.contains("雨")
    val isSnow = condition.contains("雪")
    val isThunder = condition.contains("雷")
    val isCloudy = condition.contains("云") || condition.contains("阴") || isRain || isSnow || isThunder
    val skyColors = when {
        isThunder -> listOf(Color(0xFF344458), Color(0xFF718492), Color(0xFFC8D5D6))
        isRain -> listOf(Color(0xFF52718E), Color(0xFFA8C0CD), Color(0xFFD6E2E3))
        isSnow -> listOf(Color(0xFF76AFCB), Color(0xFFCAE3EC), Color(0xFFEEF7F5))
        condition.contains("阴") -> listOf(Color(0xFF769EAE), Color(0xFFB8D2D7), Color(0xFFDFECE8))
        isCloudy -> listOf(Color(0xFF198AC0), Color(0xFF8DD0DE), Color(0xFFD8ECE2))
        else -> listOf(Color(0xFF1388D7), Color(0xFF86D8F2), Color(0xFFE2F6F3))
    }
    Canvas(modifier.background(Brush.verticalGradient(skyColors))) {
        val w = size.width
        val h = size.height
        if (isDay != false && (!isCloudy || condition.contains("晴"))) {
            val sun = androidx.compose.ui.geometry.Offset(w * 0.8f, h * 0.29f)
            drawCircle(Color(0x33FFFFFF), radius = w * 0.32f, center = sun)
            drawCircle(Color(0xFFFFD67B), radius = w * 0.075f, center = sun)
            repeat(12) { index ->
                val angle = Math.toRadians(index * 30.0)
                val dx = kotlin.math.cos(angle).toFloat()
                val dy = kotlin.math.sin(angle).toFloat()
                drawLine(Color(0xFFFFE7A9), androidx.compose.ui.geometry.Offset(sun.x + dx * w * .09f, sun.y + dy * w * .09f), androidx.compose.ui.geometry.Offset(sun.x + dx * w * .12f, sun.y + dy * w * .12f), 2.dp.toPx())
            }
        }
        fun cloud(x: Float, y: Float, scale: Float, color: Color) {
            val left = w * x
            val top = h * y
            val puff = 18.dp.toPx() * scale
            drawCircle(color, radius = puff, center = androidx.compose.ui.geometry.Offset(left, top))
            drawCircle(color, radius = puff * 1.2f, center = androidx.compose.ui.geometry.Offset(left + puff * 1.15f, top + puff * .38f))
            drawCircle(color, radius = puff * .9f, center = androidx.compose.ui.geometry.Offset(left + puff * 2.35f, top + puff * .08f))
            drawRect(color, androidx.compose.ui.geometry.Offset(left - puff, top + puff * .28f), androidx.compose.ui.geometry.Size(puff * 3.8f, puff * .75f))
        }
        val cloudColor = when {
            isThunder -> Color(0xFF667787)
            isRain -> Color(0xFFDCE6E8)
            isSnow -> Color(0xFFF4FBFF)
            condition.contains("阴") -> Color(0xFFE9F0EF)
            else -> Color(0xDDF8FFFF)
        }
        val cloudPositions = if (isCloudy) listOf(.12f, .53f, .78f) else listOf(.08f, .48f, .88f)
        cloudPositions.forEachIndexed { index, x ->
            cloud(x, .53f + (index % 2) * .045f, if (isCloudy) 1.25f else 1f, cloudColor)
        }
        // 阵雨与雷雨都绘制雨滴，确保背景和天气状态一致。
        if (isRain || isThunder) {
            repeat(22) { index ->
                val x = w * ((index * 47 % 100) / 100f)
                val y = h * (.43f + (index * 29 % 14) / 100f)
                drawLine(Color(0xDDEAF6FF), androidx.compose.ui.geometry.Offset(x, y), androidx.compose.ui.geometry.Offset(x - 6.dp.toPx(), y + 28.dp.toPx()), 2.dp.toPx())
            }
        }
        if (isSnow) {
            repeat(24) { index ->
                val x = w * ((index * 37 % 100) / 100f)
                val y = h * (.59f + (index * 17 % 35) / 100f)
                drawCircle(Color.White, radius = if (index % 3 == 0) 2.5.dp.toPx() else 1.7.dp.toPx(), center = androidx.compose.ui.geometry.Offset(x, y))
            }
        }
        if (isThunder) {
            val lightning = Path().apply {
                moveTo(w * .69f, h * .60f)
                lineTo(w * .62f, h * .69f)
                lineTo(w * .68f, h * .69f)
                lineTo(w * .63f, h * .76f)
                lineTo(w * .76f, h * .66f)
                lineTo(w * .70f, h * .66f)
                close()
            }
            drawPath(lightning, Color(0xFFFFE596))
        }
        fun ridge(points: List<Pair<Float, Float>>, color: Color) {
            val path = Path().apply {
                moveTo(0f, h)
                points.forEach { (x, y) -> lineTo(w * x, h * y) }
                lineTo(w, h)
                close()
            }
            drawPath(path, color, style = Fill)
        }
        val hills = when {
            isSnow -> listOf(Color(0xFFB7D8D7), Color(0xFF84B9B8), Color(0xFF588F91))
            isThunder -> listOf(Color(0xFF647D79), Color(0xFF476762), Color(0xFF334F4D))
            isRain -> listOf(Color(0xFF78AD9C), Color(0xFF538E80), Color(0xFF397668))
            else -> listOf(Color(0xFF48B58B), Color(0xFF218D73), Color(0xFF087F70))
        }
        ridge(listOf(0f to .70f, .12f to .64f, .28f to .70f, .45f to .59f, .62f to .68f, .82f to .61f), hills[0])
        ridge(listOf(0f to .77f, .2f to .69f, .39f to .75f, .58f to .65f, .77f to .72f, 1f to .63f), hills[1])
        ridge(listOf(0f to .87f, .15f to .79f, .33f to .86f, .52f to .77f, .75f to .83f, 1f to .74f), hills[2])
        val windmillX = w * .24f
        val windmillY = h * .76f
        val tower = Path().apply {
            moveTo(windmillX - 12.dp.toPx(), windmillY + 60.dp.toPx())
            lineTo(windmillX - 7.dp.toPx(), windmillY)
            lineTo(windmillX + 7.dp.toPx(), windmillY)
            lineTo(windmillX + 12.dp.toPx(), windmillY + 60.dp.toPx())
            close()
        }
        drawPath(tower, Color(0xFFF3E5BD))
        drawCircle(Color(0xFF8E6345), radius = 5.dp.toPx(), center = androidx.compose.ui.geometry.Offset(windmillX, windmillY))
        repeat(4) { blade ->
            val angle = Math.toRadians(blade * 90.0)
            val dx = kotlin.math.cos(angle).toFloat()
            val dy = kotlin.math.sin(angle).toFloat()
            val center = androidx.compose.ui.geometry.Offset(windmillX, windmillY)
            val tip = androidx.compose.ui.geometry.Offset(windmillX + dx * 39.dp.toPx(), windmillY + dy * 39.dp.toPx())
            drawLine(Color(0xFF77543F), center, tip, 2.dp.toPx())
            val bladeCenter = androidx.compose.ui.geometry.Offset(windmillX + dx * 34.dp.toPx(), windmillY + dy * 34.dp.toPx())
            val px = -dy * 10.dp.toPx()
            val py = dx * 10.dp.toPx()
            drawLine(Color(0xFFF2E5C1), androidx.compose.ui.geometry.Offset(bladeCenter.x - px, bladeCenter.y - py), androidx.compose.ui.geometry.Offset(bladeCenter.x + px, bladeCenter.y + py), 4.dp.toPx())
        }
    }
}
