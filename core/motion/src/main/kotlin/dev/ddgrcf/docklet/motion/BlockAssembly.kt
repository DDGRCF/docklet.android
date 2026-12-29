package dev.ddgrcf.docklet.motion

import dev.ddgrcf.docklet.motion.SculptCanvas.Canvas
import dev.ddgrcf.docklet.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.mix
import dev.ddgrcf.docklet.motion.SculptCanvas.shade
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** 五段状态灯。处理时从中央向两边亮起，查阅时沿行扫过，等待批准时两端常亮。 */
internal fun StackPose.panelLight(column: Int, dark: Int, bright: Int): Int {
    val level = when (clip) {
        "working" -> 1f + taskPulse * 2f - abs(column)
        "summarizing" -> 1f - abs(abs(column) - 2f * (1f - taskPulse))
        "approval" -> if (abs(column) == 2) 1f else 0f
        "question" -> if (column == 1) 0.42f + 0.58f * taskPulse else 0f
        else -> 1f - abs(column - 2f * taskScan)
    }
    return mix(dark, bright, level.coerceIn(0f, 1f))
}

/** 前盖压住深色止口，背壳在接缝内退一阶。尺寸均为半宽，Z 取外壳中心。 */
internal fun Canvas.casing(
    x: Float, y: Float, z: Float, w: Float, h: Float, d: Float, shell: Int, light: Int, trim: Int,
    cut: Float = 3.2f,
) {
    val rear = d * 0.28f
    val seal = mix(shell, OUTLINE_ARGB, 0.74f)
    val back = mix(shell, trim, 0.22f)
    bevel.draw(this, x, y, z + rear, w, h, d - rear, shell, topCol = light, bevel = cut)
    if (m22 < 1f) {
        val split = z - d + rear * 2f
        bevel.draw(this, x, y, split - 0.62f, w - 0.7f, h - 0.7f, cut + 0.9f, seal, bevel = cut)
        bevel.draw(this, x, y, z - d + rear - 0.8f, w - 0.8f, h - 0.8f, rear - 0.8f, back, bevel = cut)
    }
}

/** 带独立轴座的耳机或通讯器。外盖与侧向的线圈共用孔径。 */
internal fun Canvas.earphone(
    side: Int, x: Float, y: Float, w: Float, h: Float, d: Float, shell: Int, cap: Int, led: Int,
) {
    val outer = x + side * w
    polished {
        bevel.draw(this, x - side * w * 0.48f, y, 0f, w * 0.68f, h + 0.7f, d, shade(shell, 0.62f))
        bevel.draw(this, x + side * w * 0.38f, y, 0f, w * 0.62f, h, d, shell, bevel = 2.45f)
        bevel.draw(this, x + side * w * 0.96f, y, 0f, 1.6f, h - 1.6f, d - 1.6f, cap, bevel = 1.2f)
    }
    val aperture = minOf(h, d) - 2.6f
    relief(Relief.COIL, outer + side * 1.25f, y, 0f, aperture, aperture, 3.2f, shell, led, side)
    // 侧灯透过两片壳体之间的开口，远看和原来的发光耳罩保持同一色块。
    for (i in -1..1) {
        val light = if (i == 1) mix(led, shell, 0.26f) else led
        faceRect(x + side * 0.5f, y + i * h * 0.28f, d + 0.4f, w * 0.40f, h * 0.068f, light)
    }
}

/** 旋钮、指针与刻度共用轴心。旋钮随注视转动，下面的按钮留在原位。 */
internal fun Canvas.tuner(
    p: StackPose, x: Float, y: Float, z: Float, r: Float, trim: Int, ink: Int, eye: Int,
) {
    val lip = mix(ink, WHITE_ARGB, 0.30f)
    val a = (p.gazeX * 0.64f + p.neck * 1.5f - 0.4f + p.taskScan * 0.38f).coerceIn(-1.65f, 1.65f)
    polished {
        bevel.draw(this, x, y + 1.2f * r, z, r * 1.28f, 2.48f * r, 1.1f, ink, bevel = 0.94f)
        bevel.draw(this, x, y, z + 1.8f, r * 0.89f, r * 0.89f, 1.4f, lip, bevel = 1.1f, rotZ = a)
        facet(detail, x, y, z + 3.45f, r * 0.78f, r * 0.78f, 0.76f,
            trim, mix(trim, WHITE_ARGB, 0.52f), rotZ = a)
        box(x + sin(a) * r * 0.32f, y - cos(a) * r * 0.32f, z + 4.4f, 0.76f, r * 0.4f, 0.45f,
            WHITE_ARGB, rotZ = a, flat = true, edgeHighlight = false)
        for (i in -3..3) {
            val tick = i * 0.54f
            faceRect(x + sin(tick) * r, y - cos(tick) * r, z + 1.2f, 0.49f, 0.61f, WHITE_ARGB)
        }
        val bottom = y + r * 2.38f
        bevel.draw(this, x, bottom, z + 1.8f, r, r * 0.86f, 1.8f, lip, bevel = 1.3f)
        faceRect(x, bottom, z + 3.7f, r * 0.77f, r * 0.46f, ink)
        faceRect(x, bottom, z + 3.9f, r * 0.55f, r * 0.2f, eye)
    }
}

internal fun Canvas.armoredBoot(
    x: Float, y: Float, z: Float, w: Float, h: Float, d: Float, shell: Int, sole: Int, trim: Int,
) {
    bevel.draw(this, x, y + h - 1.64f, z + 0.6f, w, 1.64f, d + 0.8f, sole, bevel = 1.25f)
    bevel.draw(this, x, y - 1.2f, z, w, h - 1.2f, d, shell, bevel = 2.0f)
    bevel.draw(this, x, y, z + d - 3f, w + 0.14f, h * 0.52f, 4.2f, shell, bevel = 1.6f)
    faceRect(x, y, z + d + 1.4f, w * 0.54f, 1.35f, trim)
    if (m21 > 0f) for (i in -1..1) {
        box(x, y + h, z + i * 0.54f * d, w * 0.68f, 0.45f, d * 0.125f, mix(shell, sole, 0.45f), edgeHighlight = false)
    }
}

/** 两片护手与三个指节保持机械夹爪的开口。 */
internal fun Canvas.gripper(
    s: Int, x: Float, y: Float, z: Float, shell: Int, joint: Int, lamp: Int,
) {
    bevel.draw(this, x, y, z, 7.2f, 7.4f, 7.2f, joint, bevel = 2f)
    bevel.draw(this, x, y - 3.6f, z, 8.3f, 4.1f, 8.2f, shell, bevel = 1.65f)
    for (i in -1..1) {
        bevel.draw(this, x + i * 4.9f, y + 3.8f, z + 6.4f, 2.2f, 3.9f, 2.4f, shell, bevel = 0.84f)
    }
    bevel.draw(this, x - s * 7f, y + 1.8f, z + 0.7f, 2.4f, 4.3f, 4.7f, shell, bevel = 1.3f, rotZ = -s * 0.25f)
    faceRect(x, y - 3.3f, z + 8.4f, 3.9f, 1.25f, lamp)
}

/** 同心装甲沿三条局部轴开窗，中心的晶体在自转时始终保持在结构内部。 */
internal fun Canvas.satellite(
    x: Float, y: Float, z: Float, r: Float, color: Int, rx: Float, ry: Float,
) {
    val rim = mix(color, WHITE_ARGB, 0.35f)
    val shade = mix(color, OUTLINE_ARGB, 0.52f)
    box(x, y, z, r, r, r, shade, rotX = rx, rotY = ry, edgeHighlight = false)
    val hole = r * 0.59f
    val deep = r + 0.48f
    box(x, y, z, hole, hole, deep, rim, sideCol = color, flat = true, rotX = rx, rotY = ry)
    box(x, y, z, deep, hole, hole, color, sideCol = rim, flat = true, rotX = rx, rotY = ry)
    box(x, y, z, hole, deep, hole, color, topCol = rim, flat = true, rotX = rx, rotY = ry)
}
