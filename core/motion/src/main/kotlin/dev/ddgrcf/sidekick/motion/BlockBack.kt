package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix

// m22 是当前局部前轴在视线方向上的投影。侧面提前绘制，让凸出的背饰自然越过轮廓。
internal val Canvas.showBackDetails: Boolean get() = m22 < 0.4f

// 在头部或躯干自己的坐标系中绘制。z 是壳体背面。
internal fun Canvas.ventCover(y: Float, z: Float, shell: Int, light: Int) {
    if (!showBackDetails) return
    relief(Relief.VENT, 0f, y, z, 22f, 14f, 3.3f, shell, light, 2)
}

internal fun Canvas.catStripes(y: Float, z: Float, coat: Int, trim: Int) {
    if (!showBackDetails) return
    val stripe = mix(coat, trim, 0.68f)
    for (i in -1..1) {
        val height = if (i == 0) 13f else 9f
        box(i * 13f, y + height, z, 3.5f, height, 0.65f, stripe, edgeHighlight = false)
    }
    for (s in -1..1 step 2) box(s * 19f, y + 33f, z, 5f, 2f, 0.6f, mix(trim, WHITE_ARGB, 0.4f), rotZ = s * 0.34f)
}
