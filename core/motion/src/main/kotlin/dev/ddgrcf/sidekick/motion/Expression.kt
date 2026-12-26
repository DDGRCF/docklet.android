package dev.ddgrcf.sidekick.motion

import kotlin.math.sin

/** 相同的注意力、兴奋和困倦信号通过不同角色的耳朵、羽翼、尾巴和屏眼表达。 */
internal fun StackPose.resting(awake: Float, asleep: Float) = awake + (asleep - awake) * rest

internal fun SculptCanvas.Canvas.displayEye(
    pose: StackPose, x: Float, y: Float, z: Float, size: Float, ink: Int, side: Int,
) {
    when (pose.mood) {
        "done", "laugh", "celebrate" -> {
            faceRect(x, y - size * 0.45f, z, size * 0.67f, size * 0.27f, ink)
            faceRect(x - size * 0.75f, y, z, size * 0.25f, size * 0.48f, ink)
            faceRect(x + size * 0.75f, y, z, size * 0.25f, size * 0.48f, ink)
        }
        "failed", "angry", "scared" -> {
            faceRect(x, y + 1f, z, size * 0.76f, size * 0.55f, ink)
            faceRect(x + side * size * 0.45f, y - size * 0.72f, z, size * 0.65f, 1.5f, ink)
        }
        else -> {
            val h = size * (1.08f - pose.focus * 0.30f)
            val edge = SculptCanvas.shade(ink, 0.42f)
            val iris = SculptCanvas.mix(ink, SculptCanvas.SKY_ARGB, 0.44f)
            val light = SculptCanvas.mix(ink, SculptCanvas.WHITE_ARGB, 0.34f)
            val litPanel = ink != SculptCanvas.PUPIL_DARK_ARGB
            val upper = if (litPanel) light else edge
            val lower = if (litPanel) SculptCanvas.mix(ink, edge, 0.64f) else iris
            // 切掉四个角，保留像素方眼。虹膜、暗瞳与反射点各有深度，随注视方向移动。
            val r = size * 0.81f
            val left = x - r
            val right = x + r
            val top = y - h
            val bottom = y + h
            faceRect(x, y, z, size, h * 0.78f, edge)
            faceRect(x, y, z, r, h, edge)
            val lens = z + 0.22f
            quad(left, top, lens, upper, right, top, lens, upper,
                right, bottom, lens, lower, left, bottom, lens, lower, flat = true, outlineTag = false, zBias = 1.2f)
            faceRect(x, y, z + 0.3f, r * 0.72f, h * 0.64f, if (litPanel) ink else edge)
            val shine = x - size * (0.44f + m20 * 0.15f)
            faceRect(shine, y - h * 0.40f, z + 0.4f, size * 0.28f, h * 0.27f, SculptCanvas.WHITE_ARGB)
            faceRect(x + size * 0.43f, y + h * 0.36f, z + 0.4f, size * 0.14f, h * 0.14f, SculptCanvas.WHITE_ARGB)
            faceRect(x - size * 0.18f, y + h * 0.76f, z + 0.4f, size * 0.38f, h * 0.09f, iris)
            if (pose.focus > 0.35f) {
                val scan = sin(pose.animSec * 4f)
                faceRect(x + size * scan, y + size * 1.35f, z, size * 0.52f, 1.3f, ink)
            }
        }
    }
}
