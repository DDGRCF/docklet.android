package dev.ddgrcf.docklet.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras

/** 单独缓存静态背景，角色动画只刷新前景。 */
@Composable
internal fun AvatarScene(studio: Color?, content: @Composable BoxScope.() -> Unit) {
    val night = DockletThemeExtras.colors.isDark
    Box(Modifier.fillMaxWidth().heightIn(min = 224.dp).clip(MaterialTheme.shapes.large),
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize().graphicsLayer()) {
            if (studio != null) {
                drawStudio(studio, night)
                return@Canvas
            }
            val sky = if (night) listOf(Color(0xFF1E2949), Color(0xFF595E96), Color(0xFF967EAC))
                else listOf(Color(0xFFB4D9FC), Color(0xFFE4F5FF), Color(0xFFFFF6D7))
            drawRect(Brush.verticalGradient(sky))
            val step = size.height / 64f
            val w = size.width / step
            fun pixel(x: Float, y: Int, width: Float, height: Int, color: Color) {
                drawRect(color, Offset(x * step, y * step), Size(width * step + 0.5f, height * step + 0.5f))
            }
            val light = if (night) Color(0xFFFFF1CB) else Color(0xFFFFEDA8)
            val sun = w * 0.82f
            pixel(sun - 3, 8, 6f, 10, light)
            pixel(sun - 4, 9, 8f, 8, light)
            pixel(sun - 5, 10, 10f, 6, light)
            val cloud = Color.White.copy(alpha = if (night) 0.16f else 0.76f)
            fun cloudbank(x: Float, y: Int) {
                pixel(x, y, 22f, 2, cloud)
                pixel(x + 3, y - 2, 14f, 2, cloud)
                pixel(x + 7, y - 4, 7f, 2, cloud)
            }
            cloudbank(w * 0.13f - 10, 17)
            cloudbank(w * 0.86f - 10, 24)
            if (night) for (i in 0..26) {
                pixel(w * ((i * 37) % 101) / 100f, (i * 17) % 37, 0.55f, 1, Color.White.copy(alpha = 0.68f))
            }
            val far = if (night) Color(0xFF504F85) else Color(0xFFB4DBE6)
            val near = if (night) Color(0xFF353D70) else Color(0xFF91C9BA)
            val lawn = if (night) Color(0xFF2C3759) else Color(0xFFC0E6C2)
            for (i in 0..31) {
                val y = 31 + minOf(i, 31 - i) + (i * 3 % 5)
                pixel(i * w / 32, y, w / 32, 64 - y, far)
                val front = 40 + minOf(i, 31 - i) + (i * 2 % 3)
                pixel(i * w / 32, front, w / 32, 64 - front, near)
            }
            pixel(0f, 51, w, 13, lawn)
            for (i in 0..22) {
                val x = w * ((i * 37) % 101) / 100f
                val y = 53 + (i * 3 % 11)
                if (x < w * 0.28f || x > w * 0.72f) {
                    pixel(x, y, 2f, 1, near)
                    if (i % 3 == 0) pixel(x + 1, y - 1, 1f, 1, if (i % 2 == 0) light else Color.White)
                }
            }
        }
        content()
    }
}

/** 机芯使用连续色阶。漫反射从左上方进入，台面只反射少量外壳颜色。 */
private fun DrawScope.drawStudio(accent: Color, night: Boolean) {
    val base = if (night) Color(0xFF191B24) else Color(0xFFF2F3F7)
    val top = lerp(base, accent, if (night) 0.14f else 0.08f)
    val floor = lerp(base, accent, if (night) 0.055f else 0.025f)
    drawRect(Brush.verticalGradient(0f to top, 0.74f to base, 1f to floor))
    val light = if (night) Color(0xFFB8D1FF).copy(alpha = 0.15f) else Color.White.copy(alpha = 0.94f)
    drawRect(Brush.radialGradient(
        listOf(light, light.copy(alpha = 0f)), Offset(size.width * 0.29f, size.height * 0.09f), size.height * 0.97f,
    ))
    drawRect(Brush.radialGradient(
        listOf(accent.copy(alpha = if (night) 0.22f else 0.13f), accent.copy(alpha = 0f)),
        Offset(size.width * 0.68f, size.height * 0.66f), size.height * 0.66f,
    ))
}
