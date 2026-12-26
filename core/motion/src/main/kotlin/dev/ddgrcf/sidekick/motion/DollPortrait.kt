package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.FigurineDynamics.*
import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.HEART_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.PUPIL_DARK_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SKY_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.*

/** 局部坐标里的眼窝、角膜和表情。眼眶贴合颅骨，虹膜在眼眶内移动。 */
internal class DollPortrait(
    private val c: Canvas,
    private val model: FigurineDynamics,
    private val headY: Float,
) {
    companion object {
        private const val N = 24
        private val cosine = FloatArray(N) { cos(it * 2.0 * PI / N).toFloat() }
        private val sine = FloatArray(N) { sin(it * 2.0 * PI / N).toFloat() }

        fun screenDepth(x: Float, y: Float) = 36f - 7f * (x * x / 1024f + y * y / 484f)
    }

    private val machine = model == ROBOT
    private val reptile = model == DINO || model == DRAGON

    private fun z(x: Float, y: Float): Float {
        val v = y - headY
        if (model == ROBOT) return screenDepth(x, v - 2f)
        if (reptile) {
            val h = if (model == DINO) 35f else 32f
            return 2f + 32f * sqrt(max(0f, 1f - x * x / 1521f - v * v / (h * h)))
        }
        return model.browDepth(x, v)
    }

    /** 用颅骨曲面采样边缘，中心略高，斜视时同侧眼球沿颧骨自然缩短。 */
    fun spot(
        x: Float, y: Float, rx: Float, ry: Float, color: Int,
        layer: Float = 0f, slope: Float = 0f, light: Int = color,
    ) {
        val stride = if (rx < 3f) 3 else 2
        val lift = 0.55f + layer
        val center = z(x, y) + lift + min(0.76f, rx * 0.12f)
        var a = x + rx
        var b = y + rx * slope
        var prev = z(a, b) + lift
        var before = color
        for (i in stride..N step stride) {
            val u = x + rx * cosine[i % N]
            val v = y + ry * sine[i % N] + (u - x) * slope
            val next = z(u, v) + lift
            val tint = if (light == color) color else mix(color, light, sine[i % N] * 1.3f)
            c.tri(x, y, center, color, a, b, prev, before, u, v, next, tint,
                flat = true, outlineTag = false)
            a = u
            b = v
            prev = next
            before = tint
        }
    }

    private fun stroke(x: Float, y: Float, u: Float, v: Float, r: Float, w: Float, color: Int, lift: Float = 0f) {
        c.line(x, y, z(x, y) + lift, u, v, z(u, v) + lift, r, w, color, flat = true)
    }

    private fun eye(
        ch: PixelCharacter, p: StackPose, sd: Int, x: Float, y: Float,
        dx: Float, dy: Float, ink: Int,
    ) {
        val r = when (model) { DOG, DINO -> 7.8f; FOX -> 6.7f; ROBOT, BUNNY -> 7.1f; else -> 7.35f }
        val h = r * (when (model) { FOX -> 0.98f; DOG, BUNNY -> 1.16f; else -> 1.08f } - p.focus * 0.26f)
        val slope = sd * when (model) { FOX -> -0.24f; CAT, TIGER, DRAGON -> -0.14f; DOG -> 0.12f; else -> 0f }
        val tint = when (model) {
            CAT -> 0xFF62D6BE.toInt()
            BUNNY -> 0xFFAE84E6.toInt()
            DINO -> 0xFFBBD561.toInt()
            DRAGON -> SKY_ARGB
            DOG -> 0xFFE3935A.toInt()
            FOX -> 0xFFFFA43F.toInt()
            else -> GOLD_ARGB
        }
        val cx = x + dx
        val cy = y + dy
        if (machine) {
            val housing = 0xFF101733.toInt()
            spot(x, y, r + 2.1f, h + 2.1f, housing, light = 0xFF476696.toInt())
            spot(cx, cy, r, h, ink, 0.52f, light = WHITE_ARGB)
            spot(cx, cy - 0.4f, r * 0.72f, h * 0.73f, 0xFF155371.toInt(), 1.03f, light = 0xFF19BEB6.toInt())
            spot(cx, cy - 0.6f, r * 0.52f, h * 0.54f, ink, 1.43f)
        } else {
            val base = ch.paletteArgb[1]
            val rim = mix(base, ink, 0.32f)
            val lid = mix(base, WHITE_ARGB, if (model == TIGER || model == FOX) 0.84f else 0.57f)
            spot(x, y, r + 1.9f, h + 1.75f, rim, slope = slope, light = lid)
            spot(x, y, r + 0.5f, h + 0.6f, ink, 0.48f, slope)
            spot(cx, cy + 0.25f, r * 0.86f, h * 0.85f, mix(tint, ink, 0.63f), 0.9f, slope, tint)
            val pupil = when (model) { CAT, DRAGON -> 0.43f; FOX -> 0.49f; else -> 0.59f }
            spot(cx, cy - 0.55f, r * pupil, h * 0.66f, ink, 1.32f, slope)
            val lash = x + sd * r * 0.72f
            val rise = y + (lash - x) * slope - h * 0.72f
            stroke(x, y - h, lash, rise, 0.84f, 1.24f, ink, 1.06f)
            stroke(lash, rise, x + sd * (r + 2.4f), rise - 0.7f, 1.24f, 0.14f, ink, 1.06f)
            // 下半圈透光，靠瞳孔外缘保留窄虹膜纹路。
            for (i in 0..2) {
                val u = (i - 1) * 0.38f
                val v = sqrt(1f - u * u)
                val a = u * r
                val b = v * h + a * slope
                stroke(cx + a * 0.64f, cy + b * 0.64f, cx + a * 0.83f, cy + b * 0.83f,
                    0.43f, 0.23f, mix(tint, WHITE_ARGB, 0.58f), 1.6f)
            }
        }
        val shift = c.m20 * 1.2f
        spot(cx - r * 0.36f + shift, cy - h * 0.43f, 2.24f, 2.36f, WHITE_ARGB, 2.7f)
        spot(cx + r * 0.46f + shift, cy + h * 0.31f, 0.89f, 0.98f, WHITE_ARGB, 2.7f)
        spot(cx + r * 0.08f + shift, cy - h * 0.59f, 0.62f, 0.65f, WHITE_ARGB, 2.7f)
    }

    fun expression(ch: PixelCharacter, pose: StackPose) {
        val eyeCol = if (machine) ch.eyeArgb else PUPIL_DARK_ARGB
        val gx = (pose.gazeX * 3.6f).coerceIn(-4f, 4f)
        val gy = (-pose.gazeZ * 2.6f).coerceIn(-3f, 3f)
        val eyeY = headY + 1.2f + gy * 0.47f
        val half = if (model == DOG || model == BUNNY || reptile) 16f else 14.6f
        val mouthZ = when {
            machine -> 36.2f
            reptile -> 36.9f
            else -> SculptFur.snoutDepth(model)
        }
        val mouthX = gx * 0.15f
        val mouthY = headY + if (reptile) 17.5f else 16f
        c.anchors.face(c, gx * 0.7f, eyeY, z(half, eyeY), half, mouthX, mouthY, mouthZ)
        val front = c.m22 > 0.07f
        for (sd in -1..1 step 2) {
            val ex = sd * half + gx * 0.47f
            val dx = gx * 0.23f
            val dy = gy * 0.24f
            c.anchors.place(c, if (sd < 0) "eyeL" else "eyeR", ex + dx, eyeY + dy, z(ex + dx, eyeY + dy) + 1.4f)
            if (!front || (!machine && c.m22 + sd * c.m20 * 0.44f < 0.04f)) continue
            when {
                pose.blink || pose.mood == "stopped" -> {
                    stroke(ex - 6f, eyeY, ex, eyeY + 1.4f, 0.75f, 1.45f, eyeCol)
                    stroke(ex, eyeY + 1.4f, ex + 6f, eyeY, 1.45f, 0.75f, eyeCol)
                }
                pose.mood == "done" -> {
                    stroke(ex - 5f, eyeY + 1f, ex, eyeY - 3f, 1.8f, 2f, eyeCol)
                    stroke(ex, eyeY - 3f, ex + 5f, eyeY + 1f, 2f, 1.8f, eyeCol)
                }
                pose.loveEyes -> {
                    spot(ex - 2.8f, eyeY - 2f, 4f, 4f, HEART_ARGB)
                    spot(ex + 2.8f, eyeY - 2f, 4f, 4f, HEART_ARGB)
                    spot(ex, eyeY + 2.2f, 4.2f, 4.2f, HEART_ARGB)
                }
                pose.cryEyes -> {
                    spot(ex, eyeY, 5.8f, 5.8f, SKY_ARGB)
                    val bottom = if (model == BUNNY) headY + 13f else eyeY + 16f
                    stroke(ex, eyeY + 5f, ex + sd * 3f, bottom, 2.2f, 1.5f, SKY_ARGB)
                }
                pose.dizzy -> {
                    stroke(ex - 4.5f, eyeY - 4.5f, ex + 4.5f, eyeY + 4.5f, 1.8f, 1.8f, WHITE_ARGB)
                    stroke(ex + 4.5f, eyeY - 4.5f, ex - 4.5f, eyeY + 4.5f, 1.8f, 1.8f, WHITE_ARGB)
                }
                else -> eye(ch, pose, sd, ex, eyeY, dx, dy, eyeCol)
            }
            if (pose.angryEyes) {
                stroke(ex - sd * 6.5f, eyeY - 5.5f, ex + sd * 4.5f, eyeY - 9f,
                    2.2f, 1.25f, OUTLINE_ARGB, 1.8f)
            }
            if (machine) {
                for (i in -1..1) {
                    val x = sd * 17f + i * 2.65f
                    val y = headY + 13.3f
                    stroke(x, y + 0.9f, x + 0.52f, y - 0.9f, 0.68f, 0.68f,
                        if (pose.blushBoost) HEART_ARGB else SculptCanvas.BLUSH_ARGB, 0.32f)
                }
            } else {
                val x = sd * (if (reptile) 25f else 22.8f)
                val dark = if (pose.blushBoost) HEART_ARGB else mix(ch.paletteArgb[2], SculptCanvas.BLUSH_ARGB, 0.72f)
                val rx = if (pose.blushBoost) 6f else 4.8f
                spot(x, headY + 11.5f, rx, rx * 0.5f, dark, light = mix(dark, WHITE_ARGB, 0.46f))
            }
        }
        if (!front || machine) return
        if (reptile) c.reptileMuzzle(pose, ch, mouthX, mouthY, mouthZ)
        else SculptFur.muzzle(c, ch, model, pose, mouthX, mouthY, mouthZ)
    }
}
