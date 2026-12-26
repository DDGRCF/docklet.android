package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.SCREEN_BG_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import dev.ddgrcf.sidekick.motion.SculptCanvas.shade

/** 两圈磨砂封边将镜片嵌在壳内。环境光随相机在玻璃上滑动，不覆盖眼睛。 */
internal fun Canvas.glass(
    x: Float, y: Float, z: Float, w: Float, h: Float, d: Float,
    glass: Int = SCREEN_BG_ARGB, bevel: Float = 1.4f,
) {
    val gasket = shade(glass, 0.39f)
    val steel = mix(glass, 0xFFAAC8F4.toInt(), 0.52f)
    val cut = bevel
    polished {
        this.bevel.draw(this, x, y, z - 0.62f, w + 1.55f, h + 1.55f, d, steel, bevel = cut)
        this.bevel.draw(this, x, y, z, w, h, d, gasket, bevel = cut)
    }
    if (m22 <= 0f) return
    val f = z + d + 0.08f
    val u = w - bevel
    val v = h - bevel
    val cool = if (glass == SCREEN_BG_ARGB) 0xFF7397EE.toInt() else 0xFFFFD06D.toInt()
    val high = mix(glass, cool, 0.32f)
    val low = mix(glass, cool, 0.20f)
    val horizon = v * (0.08f + m21 * 0.30f)
    val mid = y + horizon
    val upper = y - v
    val lower = y + v
    val left = x - u
    val right = x + u
    // 下沿映出冷光，上沿的窄光条因玻璃折射而转折。
    quad(left, upper, f, high, right, upper, f, glass, right, mid, f, gasket, left, mid, f, gasket, flat = true)
    quad(left, mid, f, gasket, right, mid, f, gasket, right, lower, f, low, left, lower, f, glass, flat = true)
    val rim = mix(high, WHITE_ARGB, 0.35f)
    val bright = mix(rim, WHITE_ARGB, 0.38f)
    val width = u * (0.72f - m20 * 0.35f)
    val height = v * (0.80f + m21 * 0.37f)
    val l = f + 0.08f
    // 两束相互平行的窗光，随水平旋转改变宽度，最窄的镜片也使用归一化坐标。
    for (i in 0..1) {
        val a = if (i == 0) 0.18f else 0.77f
        val b = if (i == 0) 0.65f else 0.87f
        quad(left + width * a, upper, l, rim, left + width * b, upper, l, high,
            left, upper + height * b, l, glass, left, upper + height * a, l, high, flat = true)
    }
    quad(left, upper, l + 0.04f, bright, right, upper, l + 0.04f, high,
        right, upper + 0.68f, l + 0.04f, high, left, upper + 0.92f, l + 0.04f, rim, flat = true)
    tri(right, lower, l, rim, right - u * 0.86f, lower, l, low,
        right, lower - v * 0.58f, l, gasket, flat = true)
    quad(left, lower - 1.25f, l + 0.04f, glass, right, lower - 0.85f, l + 0.04f, low,
        right, lower, l + 0.04f, bright, left, lower, l + 0.04f, low, flat = true)
}

/** 带凹槽的紧固件，沿壳体局部 Z 轴放置。 */
internal fun Canvas.rivet(x: Float, y: Float, z: Float, r: Float, metal: Int) {
    val dark = mix(metal, SculptCanvas.OUTLINE_ARGB, 0.62f)
    bevel.draw(this, x, y, z, r, r, r * 0.44f, dark, bevel = r * 0.42f)
    bevel.draw(this, x, y, z + r * 0.33f, r * 0.74f, r * 0.74f, r * 0.35f,
        metal, bevel = r * 0.32f)
    faceRect(x, y, z + r * 0.69f, r * 0.5f, r * 0.14f, dark)
}

/** 镶嵌的菱形宝石，四瓣切面共享中心的高点。 */
internal fun Canvas.jewel(x: Float, y: Float, z: Float, w: Float, h: Float, color: Int) {
    val glint = mix(color, WHITE_ARGB, 0.75f)
    val deep = shade(color, 0.60f)
    val peak = z + w * 0.52f
    for (side in -1..1 step 2) {
        val edge = if (side < 0) glint else color
        tri(x, y - h, z, glint, x + w * side, y, z, edge, x, y, peak, color)
        tri(x, y, peak, color, x + w * side, y, z, edge, x, y + h, z, deep)
    }
}
