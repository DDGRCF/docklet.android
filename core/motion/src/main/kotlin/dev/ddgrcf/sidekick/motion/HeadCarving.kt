package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import dev.ddgrcf.sidekick.motion.SculptCanvas.shade
import kotlin.math.cos
import kotlin.math.sin

/** 从耳根沿同一铰链搭起阶梯耳廓。内片下沉，两侧浅色绒边和顶端折角随耳朵一起转动。 */
internal fun Canvas.foldedEar(
    x: Float, y: Float, side: Int, tilt: Float, half: Float, depth: Float, width: Float,
    shell: Int, inner: Int,
) {
    val sn = sin(tilt)
    val cs = cos(tilt)
    val tip = half * 2f + 2f
    fun tier(offset: Float, up: Float, z: Float, w: Float, h: Float, d: Float, color: Int, cut: Float) {
        bevel.draw(this, x + side * offset * cs + up * sn, y + side * offset * sn - up * cs,
            z, w, h, d, color, bevel = cut, rotZ = tilt)
    }
    val rim = mix(inner, WHITE_ARGB, 0.5f)
    satin {
        tier(0f, half, 0f, width, half + 1.2f, depth, shell, 2.3f)
        tier(width * 0.18f, tip, 0f, width * 0.7f, width * 0.51f, depth * 0.82f, shell, 2.35f)
        tier(width * 0.33f, tip + width * 0.43f, 0f, width * 0.38f, width * 0.25f, depth * 0.57f, shell, 1.65f)
        tier(0f, half + 1f, depth, width * 0.76f, half * 0.75f, 1.32f, shade(inner, 0.70f), 0.98f)
        tier(0f, half, depth + 1.22f, width * 0.56f, half * 0.61f, 0.74f, inner, 0.61f)
        tier(width * 0.24f, tip - 0.4f, depth * 0.84f, width * 0.36f, 3f, 1.2f, inner, 0.86f)
        for (i in -1..1 step 2) {
            tier(i * width * 0.56f, half * 0.64f, depth + 1.6f, width * 0.14f, half * 0.26f, 1.3f, rim, 0.92f)
            tier(i * width * 0.24f, half * 0.48f, depth + 1.96f, width * 0.13f, half * 0.15f, 0.8f, rim, 0.62f)
        }
        tier(0f, half * 0.82f, -depth, width * 0.44f, half * 0.20f, 0.62f, mix(shell, inner, 0.45f), 0.45f)
    }
}

/** 沿面颊轮廓向后包住头部，下颌颜色从正面自然延伸至侧面。 */
internal fun Canvas.muzzleRuff(side: Int, y: Float, x: Float, z: Float, coat: Int, cream: Int) {
    val shade = mix(coat, cream, 0.50f)
    satin {
        bevel.draw(this, side * (x - 8.8f), y, z - 1f, 11.2f, 10.8f, 4.6f, cream, bevel = 3.5f)
        for (i in 0..2) {
            val soft = if (i == 0) cream else shade
            val py = y + i * 4f
            val pz = z - 11f - i * 14f
            bevel.draw(this, side * (x - 1.8f), py, pz, 4.9f - i * 0.76f,
                10.6f - i * 1.8f, 9.6f, soft, bevel = 2.9f, rotZ = side * 0.16f)
            if (i < 2) bevel.draw(this, side * x, py - 11f, pz + 2.4f,
                2.4f, 3.8f, 3.2f, soft, bevel = 1.5f, rotZ = side * 0.28f)
        }
    }
}

/** 叶片沿中肋分成起伏的两个面，叶尖收束，叶柄与叶基重合。 */
internal fun Canvas.foldedLeaf(x: Float, y: Float, angle: Float, length: Float, color: Int) {
    val cs = cos(angle)
    val sn = sin(angle)
    val mx = x + length * cs * 0.56f
    val my = y + length * sn * 0.56f
    val tx = x + length * cs
    val ty = y + length * sn
    val hi = mix(color, WHITE_ARGB, 0.44f)
    for (s in -1..1 step 2) {
        val side = if (s > 0) shade(color, 0.81f) else hi
        val px = mx - sn * s * length * 0.32f
        val py = my + cs * s * length * 0.32f
        for (v in -1..1 step 2) {
            tri(x, y, 0f, color, mx, my, v * 4.4f, hi, px, py, 0f, side)
            tri(mx, my, v * 4.4f, hi, tx, ty, 1f, color, px, py, 0f, side)
        }
    }
}

/** 生长方向沿着颊毛向后展开。每撮毛从侧面隆起，尖端收回到主壳上。 */
internal fun Canvas.cheekTuft(
    s: Int, x: Float, y: Float, z: Float, height: Float, length: Float, fall: Float, color: Int,
) {
    val center = x + s * 2.1f
    val tipY = y + fall
    val tipZ = z - length
    val midY = y + fall * 0.42f
    val midZ = z - length * 0.4f
    val light = mix(color, WHITE_ARGB, 0.27f)
    val shade = shade(color, 0.76f)
    val edge = x + s * 0.14f
    tri(edge, y, z, color, center, midY, midZ, light, edge, midY - height, midZ, light)
    tri(edge, midY - height, midZ, light, center, midY, midZ, light, edge, tipY, tipZ, color)
    tri(edge, y, z, color, center, midY, midZ, color, edge, midY + height, midZ, shade)
    tri(edge, midY + height, midZ, shade, center, midY, midZ, color, edge, tipY, tipZ, color)
}

/** 朝后的一片屏幕以反向前轴绘制，让镜片、屏幕和表情沿着同一方向叠加。 */
internal inline fun Canvas.reverseScreen(draw: Canvas.() -> Unit) {
    m00 = -m00; m10 = -m10; m20 = -m20
    m02 = -m02; m12 = -m12; m22 = -m22
    try {
        draw()
    } finally {
        m00 = -m00; m10 = -m10; m20 = -m20
        m02 = -m02; m12 = -m12; m22 = -m22
    }
}
