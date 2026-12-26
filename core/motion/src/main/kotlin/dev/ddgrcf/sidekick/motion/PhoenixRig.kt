package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.MINT_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.PUPIL_DARK_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import dev.ddgrcf.sidekick.motion.SculptCanvas.shade
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val RING_SIDES = 16

/** 同一画布串行绘制。翼面、尾羽和躯干轮流使用两排顶点，单根羽片有自己的工作区。 */
internal class PhoenixBuffer {
    val rows = Array(2 * RING_SIDES) { Vec3() }
    val colors = IntArray(2 * RING_SIDES)
    val plume = Array(6) { Vec3() }
}

/** 赤凤。骨架、飞羽、尾羽共用连续时钟，动作混合只改变振幅和姿势。 */
internal class PhoenixRig(private val c: Canvas, ch: PixelCharacter, private val pose: StackPose) {
    private companion object {
        val cosRing = FloatArray(RING_SIDES) { cos(it * 2.0 * kotlin.math.PI / RING_SIDES).toFloat() }
        val sinRing = FloatArray(RING_SIDES) { sin(it * 2.0 * kotlin.math.PI / RING_SIDES).toFloat() }
    }

    private val red = ch.paletteArgb[1]
    private val orange = ch.paletteArgb[2]
    private val ember = ch.paletteArgb[8]
    private val gold = ch.paletteArgb[9]
    private val cream = mix(gold, WHITE_ARGB, 0.68f)
    private val wine = mix(ember, 0xFF4E0F38.toInt(), 0.46f)
    private val midnight = 0xFF321C49.toInt()
    private val peacock = 0xFF086F80.toInt()
    private val plumeRows = c.phoenix.plume
    private val rows = c.phoenix.rows
    private val colors = c.phoenix.colors
    private val form = ch.form
    private val t = pose.animSec
    private val rest = pose.rest
    private val motion = PhoenixMotion(pose, form)
    private val y = motion.y
    private val facing = pose.scene?.facing ?: 0f
    private val glance = -sin(facing) * (-cos(facing)).coerceAtLeast(0f) *
        (0.45f + 0.92f * sin(1.64f * t).coerceAtLeast(0f)) * (1f - rest)
    private val head = Vec3(
        pose.gazeX * 2.4f + sin(t * 2f) * 2f + 16f * motion.bank + 4f * glance,
        y - 43f + rest * 17f + pose.focus * 5f - pose.gazeZ * 3f + pose.balanceY * 5f +
            motion.lift * 3f - pose.excitement * 4f + 4f * motion.recoil - motion.reach * 3f,
        20f + pose.focus * 6f + motion.glide * 4f + 12f * pose.depth + 5f * motion.reach + 8f * motion.cruise,
    )

    fun draw() {
        // 外侧短尾羽从尾综骨向两侧展开，随主尾同相位摆动。
        val k = form.crest
        if (k > 0f) for (s in -1..1 step 2) for (i in 0..1) {
            val sway = sin(t * 3.3f + s * 0.8f - i * 0.6f)
            val root = Vec3(0f, y + 16f, -18f)
            val tip = root.offset((s * (85f - i * 12f + 6f * sway) - 9f * motion.rudder(0.6f)) * k,
                (20f + i * 24f + sway * 6f - rest * 10f + motion.tailLift(0.6f)) * k, -24f * k)
            plume(root, tip, 12f * k, -s * k * 18f, red, gold, true)
            plume(root, tip, 5f * k, -s * k * 18f, orange, cream)
        }
        for (i in -2..2) tail(i)
        wing(-1f)
        wing(1f)
        torso()
        face()
    }

    private fun Vec3.offset(x: Float, y: Float, z: Float) = Vec3(this.x + x, this.y + y, this.z + z)

    private fun Vec3.place(from: Vec3, dx: Float, dy: Float, dz: Float) = set(from.x + dx, from.y + dy, from.z + dz)

    private fun stroke(a: Vec3, b: Vec3, r: Float, end: Float, color: Int, tip: Int = color) {
        c.line(a.x, a.y, a.z, b.x, b.y, b.z, r, end, color, tip)
    }

    private fun strip(a: Vec3, b: Vec3, d: Vec3, e: Vec3, ca: Int, cb: Int, cd: Int, ce: Int) {
        c.quad(a.x, a.y, a.z, ca, b.x, b.y, b.z, cb, d.x, d.y, d.z, cd, e.x, e.y, e.z, ce)
    }

    /** 羽轴按弧线弯曲，两侧羽片共用隆起的脊线，羽缘随轴的切线转向。 */
    private fun plume(
        a: Vec3, b: Vec3, width: Float, bend: Float, root: Int, tip: Int,
        quill: Boolean = false, twist: Float = 0f,
    ) {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val dz = b.z - a.z
        val scale = bend * 4f / sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
        val bx = -dy * scale
        val by = dx * scale
        var left = a
        var spine = a
        var right = a
        var color = root
        var shadow = shade(root, 0.64f)
        val n = if (quill) 12 else 7
        for (i in 1..n) {
            val u = i.toFloat() / n
            val bow = u * (1f - u)
            val x = a.x + u * dx + bow * bx
            val yp = a.y + u * dy + bow * by
            val z = a.z + u * dz
            val tx = dx + (1f - 2f * u) * bx
            val ty = dy + (1f - 2f * u) * by
            val w = width * bow * (5.6f - 3.2f * u)
            val k = w / sqrt(tx * tx + ty * ty).coerceAtLeast(1f)
            var wx = -ty * k
            var wy = tx * k
            var wz = 0f
            // 绕三维羽轴扭转羽片，根部固定，越靠近羽尖越顺应气流。
            if (twist != 0f) {
                val angle = twist * u
                val ct = cos(angle)
                val st = sin(angle) / sqrt(tx * tx + ty * ty + dz * dz).coerceAtLeast(1f)
                wx = (-ty * ct - tx * dz * st) * k
                wy = (tx * ct - ty * dz * st) * k
                wz = (tx * tx + ty * ty) * st * k
            }
            val row = (i % 2) * 3
            // 外翈沿风向收窄，羽尖两侧的缺口错开。背面与正面共用该轮廓。
            val cut = quill && i in 6..10
            val near = if (cut && i % 3 == 0) 0.69f else 1f
            val far = if (cut && i % 3 == 1) 0.63f else 0.92f
            val l = plumeRows[row].set(x + wx * near, yp + wy * near, z + wz * near)
            val m = plumeRows[row + 1].set(x, yp, z + w * 0.27f)
            val r = plumeRows[row + 2].set(x - wx * far, yp - wy * far, z - wz * far)
            val light = when {
                !quill -> mix(root, tip, u * u)
                u < 0.55f -> mix(wine, root, u / 0.55f)
                else -> mix(root, tip, (u - 0.55f) / 0.45f)
            }
            val dark = mix(wine, light, 0.31f + 0.47f * u)
            strip(left, spine, m, l, shadow, color, light, dark)
            strip(spine, right, r, m, color, shadow, dark, light)
            if (quill && i in 3 until n) {
                // 羽枝沿曲面从羽轴向后扫，细支与绒支之间保留暗沟。
                for (side in -1..1 step 2) {
                    val vane = if (side < 0) l else r
                    val start = if (side < 0) 0.14f else 0.35f
                    val barb = mix(light, cream, if (i % 3 == 0) 0.54f else 0.26f)
                    c.tri(spine.x, spine.y, spine.z, barb,
                        spine.x + (m.x - spine.x) * start, spine.y + (m.y - spine.y) * start,
                        spine.z + (m.z - spine.z) * start, light, vane.x, vane.y, vane.z,
                        if (i % 2 == 0) light else dark, flat = true, zBias = 0.12f)
                }
                val glint = mix(light, cream, 0.58f)
                c.line(spine.x, spine.y, spine.z, m.x, m.y, m.z,
                    0.77f - 0.48f * (i - 1) / n, 0.77f - 0.48f * u, glint, flat = true)
            }
            left = l
            spine = m
            right = r
            color = light
            shadow = dark
        }
    }

    private fun wing(s: Float) {
        val wing = motion.Wing(s)
        val shoulder = wing.shoulder
        val elbow = wing.elbow
        val wrist = wing.wrist
        val finger = wing.finger
        c.anchors.place(c, if (s < 0f) "elbowL" else "elbowR", elbow.x, elbow.y, elbow.z)
        c.anchors.place(c, if (s < 0f) "pawL" else "pawR", wrist.x, wrist.y, wrist.z)

        // 次级飞羽沿肩到腕的二次曲线排列。肩侧短，腕侧衔接初级飞羽扇面。
        fun leading(u: Float, out: Vec3): Vec3 {
            val v = 1f - u
            val w0 = v * v
            val w1 = 2f * v * u
            val w2 = u * u
            return out.set(
                w0 * shoulder.x + w1 * elbow.x + w2 * wrist.x,
                w0 * shoulder.y + w1 * elbow.y + w2 * wrist.y,
                w0 * shoulder.z + w1 * elbow.z + w2 * wrist.z,
            )
        }
        var prev = shoulder
        var edge = rows[1].place(shoulder, 0f, 22f, -14f)
        for (i in 1..6) {
            val u = i / 6f
            val row = (i % 2) * 2
            val a = leading(u, rows[row])
            val b = rows[row + 1].place(a, s * (2f + 5f * u), 21f - 3f * u, -14f)
            strip(prev, a, b, edge, orange, orange, ember, ember)
            val end = rows[4].place(b, s * (u * 5f - rest * 11f), 12f + 9f * sin(3.14f * u), -7f)
            plume(prev, end, 10.5f - u, s * 5.6f, ember, orange, true)
            plume(rows[4].place(prev, 0f, -1f, 4f), rows[5].place(b, 3f * s, 4f, 7f), 8.6f, s * 3.2f, ember, gold)
            plume(rows[4].place(prev, -s * 3f, 1f, -4f), rows[5].place(b, 8f * s, 6f, -6f), 8.3f, s * 2f,
                wine, if (i % 2 == 0) gold else orange)
            prev = a
            edge = b
        }

        for (i in 0..6) {
            val u = i / 6f
            val a = rows[0].along(wrist, finger, u * 0.66f)
            val end = wing.primaryTip(u, rows[1])
            val arc = -s * (3.5f + 6f * u - 4f * wing.fold)
            plume(a, end, 10.8f - u * 3.1f, arc, if (i % 2 == 0) ember else red,
                if (i >= 4) cream else gold, true, wing.twist * u)
            plume(rows[2].place(a, 0f, 0f, 3f), rows[3].along(a, end, 0.52f), 7f, arc * 0.74f, red, gold)
            val covert = rows[3].along(a, end, 0.41f + 0.08f * u)
            covert.z -= 4f
            plume(rows[2].place(a, -s * 2f, -2f, -3.6f), covert, 7.2f - u, arc * 0.53f, wine, orange)
        }
        // 前缘的小覆羽包住肩、肘、腕，肩部与胸羽叠接。
        for (i in 0..5) {
            val u = i / 6f
            val a = leading(u, rows[0])
            val b = leading(u + 0.2f, rows[1])
            plume(rows[2].place(a, -s * 4f, 1f, 4f), rows[3].place(b, s * 4f, 12f, 2f), 9f - u * 2f,
                -s * 5f, orange, cream)
        }
        plume(leading(0.72f, rows[0]), rows[1].place(finger, 0f, -4f, 2f), 5.2f, -s * 3f, red, gold)
        plume(rows[2].place(leading(0.70f, rows[0]), 0f, 2f, 6f), rows[1].place(finger, 0f, 8f, 6f),
            5f, -s * 3f, ember, cream)
    }

    private fun Vec3.along(a: Vec3, b: Vec3, u: Float) = set(
        a.x + (b.x - a.x) * u, a.y + (b.y - a.y) * u, a.z + (b.z - a.z) * u,
    )

    private fun tail(index: Int) {
        val side = index.toFloat()
        val rank = abs(side)
        val fan = side * (23f + form.softness * 7f - 8f * rest + 4f * pose.excitement + 3f * motion.reach + 2f * cos(motion.phase - 1.4f) * motion.power)
        val length = 65f + form.softness * 10f - rank * 10f - 6f * motion.recoil
        val rhythm = t * 3.3f + side * 0.34f
        // 从尾综骨到羽眼逐段延迟，根部随躯干升降，末端保留上一拍的惯性。
        fun axis(u: Float, out: Vec3): Vec3 {
            val rudder = motion.rudder(u)
            val sway = ((14f - 8f * rest) * pose.motionScale * sin(rhythm - u * 5.6f) + 15f * pose.earLag - 18f * rudder) * u
            return out.set(
                side * 3f + fan * u + sway,
                y + 18f + length * u + u * (motion.tailLift(u) + 4f * cos(rhythm - 4.5f * u) - 14f * motion.cruise - side * 4f * rudder),
                -9f - (24f + 6f * rank + 14f * motion.glide + 12f * pose.depth + 18f * motion.cruise) * u + u * 7f * sin(rhythm - 4f * u),
            )
        }
        var l = axis(0f, rows[1])
        var m = l
        var r = l
        for (i in 1..10) {
            val u = i / 12f
            val row = (i % 2) * 3
            val a = axis(u, rows[row + 1])
            val w = 7f - 4f * sin(2.5f * u)
            val left = rows[row].place(a, -w, 0f, -w * 0.24f)
            val right = rows[row + 2].place(a, w, 0f, -w * 0.24f)
            strip(l, m, a, left, wine, orange, orange, wine)
            strip(m, r, right, a, gold, red, red, gold)
            if (i in 3..8) {
                stroke(m, a, 0.56f, 0.48f, gold, cream)
                stroke(m, left, 0.44f, 0.19f, orange, red)
                stroke(m, right, 0.45f, 0.2f, cream, red)
            }
            l = left
            m = a
            r = right
        }
        // 羽眼使用 rows[0..21]，两端点保持独立。
        val end = axis(1f, rows[22])
        val root = axis(0.74f, rows[23])
        val drift = side * 5f + sin(rhythm - 5.8f) * 7f
        val tip = rows[24].place(end, drift, 25f - rank * 2f, -6f)
        eyeFeather(root, tip, side * 2f)
        if (form.radiance > 0f) c.glowSph(tip.x, tip.y, tip.z, 10f * form.radiance, gold)
    }

    /** 金环和翠眼直接嵌在同一曲面，斜视和背视也保持轮廓。 */
    private fun eyeFeather(a: Vec3, b: Vec3, bend: Float) {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
        val nx = -dy / len
        val ny = dx / len
        // 同一曲面向外依次走过靛色瞳、翠羽、墨线、金圈和绯红的羽缘。
        for (i in 0..10) {
            rows[i].set(a.x, a.y, a.z)
            colors[i] = red
        }
        for (i in 1..14) {
            val u = i / 14f
            val bow = u * (1f - u) * 4f
            val mid = rows[25].place(a, dx * u + nx * bow * bend, dy * u + ny * bow * bend, (b.z - a.z) * u)
            val row = (i % 2) * 11
            val previous = 11 - row
            val width = (13.8f - 7.2f * u) * bow * (if (i == 9 || i == 11) 0.85f else 1f)
            val ring = width * (0.86f - abs(u - 0.46f) * 1.68f).coerceAtLeast(0f)
            val iris = ring * (0.78f - abs(u - 0.46f) * 1.51f).coerceAtLeast(0f)
            val pupil = iris * (0.58f - abs(u - 0.46f) * 2.77f).coerceAtLeast(0f)
            for (j in -5..5) {
                val d = when (abs(j)) {
                    5 -> width
                    4 -> ring
                    3 -> ring * 0.86f
                    2 -> iris
                    1 -> pupil
                    else -> 0f
                }
                val tint = when (abs(j)) {
                    5 -> mix(wine, red, u)
                    4 -> mix(gold, cream, u)
                    3 -> peacock
                    2 -> if (iris > 0f) MINT_ARGB else gold
                    1 -> if (pupil > 0f) peacock else if (iris > 0f) MINT_ARGB else orange
                    else -> if (pupil > 0f) midnight else cream
                }
                val sign = if (j < 0) -1f else 1f
                val k = j + 5
                val lo = row + k
                val hi = previous + k
                val p = rows[lo].place(mid, nx * d * sign, ny * d * sign, (width - d) * 0.31f)
                colors[lo] = tint
                if (k > 0) strip(rows[hi - 1], rows[hi], p, rows[lo - 1],
                    colors[hi - 1], colors[hi], tint, colors[lo - 1])
                if (j == 0 && i == 6) c.sph(p.x - 0.9f, p.y, p.z + 0.33f,
                    0.84f, cream, flat = true, outlineTag = false)
            }
        }
    }

    /** 从头顶连续放样到尾根。每圈的前后径独立，胸口饱满，颈后收窄。 */
    private fun torso() {
        val n = RING_SIDES
        for (i in 0 until n) {
            rows[i].place(head, 0f, -14f, 0f)
            colors[i] = orange
        }
        var previous = 0
        fun ring(center: Vec3, width: Float, depth: Float, back: Int, front: Int, feathers: Float = 0f) {
            val row = n - previous
            for (i in 0 until n) {
                val z = cosRing[i]
                rows[row + i].place(center, sinRing[i] * width, 0f, z * depth)
                colors[row + i] = mix(back, front, z.coerceAtLeast(0f))
            }
            var last = n - 1
            for (i in 0 until n) {
                strip(rows[previous + last], rows[previous + i], rows[row + i], rows[row + last],
                    colors[previous + last], colors[previous + i], colors[row + i], colors[row + last])
                // 毛领底端依附下一个截面，俯冲时不会脱离脖颈。后颈羽长，喉部覆羽短。
                if (feathers > 0f) {
                    val a = rows[previous + i]
                    val b = rows[row + i]
                    val nx = sinRing[i]
                    val nz = cosRing[i]
                    val length = feathers * (1.14f - 0.23f * nz + 0.11f * (i % 2))
                    val dx = (b.x - a.x) * length
                    val dy = (b.y - a.y) * length
                    val dz = (b.z - a.z) * length
                    val warm = 0.5f + 0.5f * nz
                    c.furLock(a.x, a.y, a.z,
                        a.x + dx + 1.6f * nx, a.y + dy, a.z + dz + 1.66f * nz,
                        nx, 0f, nz, 3f + 0.91f * warm, mix(wine, orange, warm),
                        mix(red, cream, warm * warm), i)
                }
                last = i
            }
            previous = row
        }
        val shoulder = Vec3(0f, y - 6f, 5f)
        val throat = head.offset(-1.8f, 9f, -1f)
        ring(head.offset(-2f, -11f, -1f), 10f, 9f, red, orange)
        ring(head.offset(0f, -6f, 0f), 14.5f, 13.6f, ember, red)
        ring(head, 16f, 14.4f, ember, red)
        ring(head.offset(0f, 5f, 0f), 14.5f, 13.6f, ember, red)
        ring(throat, 11.6f, 11.6f, wine, orange, 1.48f)
        ring(throat + (shoulder - throat) * 0.36f + Vec3(-5.5f, 0f, 0f), 9f, 10f, ember, gold, 1.21f)
        ring(throat + (shoulder - throat) * 0.74f + Vec3(-3f, 0f, 0f), 12.3f, 13.6f, ember, orange, 1.04f)
        ring(shoulder, 17f, 16.6f, ember, orange, 1.11f)
        ring(Vec3(0f, y + 4f, 2f), 19f, 18f, wine, red)
        ring(Vec3(0f, y + 14f, -2f), 16f, 16f, wine, red)
        ring(Vec3(0f, y + 23f, -7f), 11f, 10f, wine, ember)
        ring(Vec3(0f, y + 30f, -10f), 2f, 2f, wine, ember)
        c.jewel(0f, y + 2f, 24f, 4.6f, 7.6f, gold)
        c.jewel(0f, y + 2f, 25.9f, 2.8f, 5f, red)
        c.anchors.place(c, "body", 0f, y, 2f)
        c.anchors.place(c, "feet", 0f, y + 33f - 3f * motion.lift + 3f * rest, 6f)
        for (side in -1..1 step 2) {
            val s = side.toFloat()
            // 两排肩背覆羽贴住后颈和尾综骨，转到背面能看清羽流汇入长尾。
            for (i in 0..2) {
                val a = Vec3(s * (3f + i * 3f), y - 7f + i * 4f, -10f - i)
                val tip = Vec3(s * (1f + i * 3f) - motion.steering * 2f, y + 19f - i * 4f, -18f + i)
                plume(a, tip, 6.2f - 0.6f * i, -s * 2.8f, ember, if (i == 0) gold else orange, true)
            }
            // 披肩、颈侧绒羽和胸甲边缘的短金羽。
            for (i in 0..2) {
                val a = Vec3(s * (4f + i * 4f), y - 13f + i * 3f, 22f - i * 2f)
                plume(a, a.offset(-s * 4f, 19f - 2f * i, 1f - i), 5.8f, -s * 3f, orange, gold)
            }
            val a = Vec3(s * 7f, y + 16f, 3f)
            val tuck = motion.cruise + 0.6f * motion.circling
            val ankle = a.offset(s * 3f, 12f - 3f * motion.lift - 5f * tuck, -2f - 7f * tuck)
            val foot = ankle.offset(s * 2f, 5f + rest * 3f, 5f)
            stroke(a, ankle, 3.2f, 1.7f, ember, GOLD_ARGB)
            stroke(ankle, foot, 1.9f, 1.4f, GOLD_ARGB)
            for (digit in -1..1) {
                val claw = rows[0].place(foot, digit * (2.92f - 1.1f * tuck), 2.1f, 3.9f - abs(digit))
                stroke(foot, claw, 1.26f, 0.87f, GOLD_ARGB, orange)
                stroke(claw, rows[1].place(claw, digit * 0.51f, 2.11f, -0.5f), 0.87f, 0.14f, wine, midnight)
            }
            c.anchors.place(c, if (s < 0f) "footL" else "footR", foot.x, foot.y, foot.z)
        }
        plume(Vec3(0f, y - 15f, 23f), Vec3(0f, y + 15f, 17f), 7.4f, 0f, cream, orange)
    }

    private fun face() {
        val yaw = pose.gazeX * 0.16f + pose.neck * 0.36f + 0.13f * sin(t * 1.8f) +
            0.17f * motion.cruise * sin(motion.air) + 0.36f * motion.turn + 0.31f * motion.steering + glance
        val pitch = pose.balanceY * 0.13f + rest * 0.32f - pose.gazeZ * 0.14f +
            0.08f * sin(motion.phase - 1.4f) * motion.power + pose.focus * 0.16f
        val front = Vec3(cos(pitch) * sin(yaw), sin(pitch), cos(pitch) * cos(yaw))
        val down = Vec3(-sin(pitch) * sin(yaw), cos(pitch), -sin(pitch) * cos(yaw))
        val across = Vec3(cos(yaw), 0f, -sin(yaw))
        fun local(x: Float, y: Float, z: Float) = Vec3(
            head.x + front.x * x + down.x * y + across.x * z,
            head.y + front.y * x + down.y * y,
            head.z + front.z * x + down.z * y + across.z * z,
        )
        val mouth = local(26f, 3f, 0f)
        c.anchors.place(c, "mouth", mouth.x, mouth.y, mouth.z)
        c.anchors.place(c, "head", head.x, head.y - 14f, head.z)
        for (i in 0..2) {
            val flex = sin(t * 4.2f - i * 0.82f) * 3.8f + motion.lift * 3f + pose.earLag * 7f
            val a = local(-1f, -7f + i, 0f)
            val spread = (i - 1) * (18f + form.reach * 3f)
            val tip = local(-30f - i * 8f - form.reach * 15f,
                -40f - 7f * form.crest + abs(i - 1) * 11f + flex + rest * 10f, spread - 7f * motion.steering)
            if (form.radiance > 0f) c.glowSph(tip.x, tip.y, tip.z, 8f * form.radiance, gold)
            plume(a, tip, 6.5f - i * 0.6f, 6f - i, if (i == 1) red else orange,
                if (i == 0) cream else gold, true)
        }
        // 上下喙在同一颌关节开合，钩尖固定在上喙。
        val open = if (pose.surprisedMouth || pose.mood == "sing") 5f else pose.excitement * 2f
        val beakRoot = local(11f, -3f, 0f)
        val beakTop = local(21f, -2.3f, 0f)
        val hook = local(28f, 7f, 0f)
        val lower = local(24f, 4.5f + open, 0f)
        stroke(local(11f, 4.5f, 0f), lower, 3.6f, 1.2f, wine, orange)
        for (side in -1..1 step 2) {
            val s = side.toFloat()
            fun cheek(x: Float, y: Float, z: Float) = local(x, y, z * s)
            val hinge = cheek(11f, 3.5f, 6.7f)
            val edge = cheek(23f, 2.8f, 3.2f)
            c.polished {
                strip(beakRoot, hinge, edge, beakTop, gold, orange, GOLD_ARGB, cream)
                tri(beakTop.x, beakTop.y, beakTop.z, cream, edge.x, edge.y, edge.z, GOLD_ARGB,
                    hook.x, hook.y, hook.z, wine)
            }
            stroke(hinge, edge, 0.76f, 0.44f, wine, ember)
            stroke(cheek(15f, 0f, 4.6f), cheek(17f, 0f, 4.1f), 0.74f, 0.43f, wine)
            for (i in 0..2) {
                val top = cheek(8f, 1f + i * 2f, 11f)
                val end = cheek(-13f - 3f * i, -9f + i * 8f, 25f - 4f * i)
                plume(top, end, 3.9f - 0.53f * i, -2.6f * s, wine, if (i == 2) gold else orange)
            }
            plume(cheek(10f, -6f, 8f), cheek(-14f, -15f, 22f), 4.2f, 2.6f * s, gold, orange)
            plume(cheek(9f, 3.5f, 11f), cheek(-18f, 7f, 14f), 3f, -2.5f, gold, ember)
            // 瞳孔、虹膜和眼眶共用头骨曲面。转到侧面时远眼渐窄，背面由头骨自己遮挡。
            fun eye(u: Float, v: Float, height: Float = 0f, out: Vec3 = Vec3()): Vec3 {
                val f = 11.5f + 0.66f * u
                val r = s * (10.1f - 0.75f * u)
                val d = v - 1.8f
                val x = front.x * f + across.x * r + down.x * d
                val y = front.y * f + down.y * d
                val z = front.z * f + across.z * r + down.z * d
                val radius = sqrt(x * x / (16f * 16f) + y * y / (14f * 14f) + z * z / (14.4f * 14.4f))
                val scale = (1.024f + height * 0.065f) / radius
                return out.set(head.x + x * scale, head.y + y * scale, head.z + z * scale)
            }
            fun oval(x: Float, y: Float, w: Float, h: Float, height: Float, color: Int) {
                // 羽片和眼睛依次绘制，复用三个顶点即可完成整个扇面。
                val center = eye(x, y, height, plumeRows[0])
                var prev = eye(x + w, y, height, plumeRows[1])
                for (j in 1..RING_SIDES) {
                    val k = j % RING_SIDES
                    val next = eye(x + w * cosRing[k], y + h * sinRing[k], height, plumeRows[1 + j % 2])
                    c.tri(center.x, center.y, center.z, color, prev.x, prev.y, prev.z, color,
                        next.x, next.y, next.z, color, flat = true, outlineTag = false)
                    prev = next
                }
            }
            val e = eye(0f, 0f)
            c.anchors.place(c, if (side < 0) "eyeL" else "eyeR", e.x, e.y, e.z)
            if (pose.blink || rest > 0.83f) {
                stroke(eye(-4.8f, -1.2f), e, 0.8f, 1.4f, PUPIL_DARK_ARGB)
                stroke(e, eye(4.8f, -1.2f), 1.4f, 0.8f, PUPIL_DARK_ARGB)
            } else {
                val height = 4.92f - pose.focus * 0.82f
                val gx = 0.5f - s * pose.gazeX.coerceIn(-1.4f, 1.4f) * 0.74f
                val gy = -pose.gazeZ.coerceIn(-1.4f, 1.4f) * 0.42f
                stroke(eye(-8.9f, -4.1f), eye(-1f, -1.6f), 0.36f, 2.8f, midnight)
                oval(0f, 0f, 7.2f, height, 0f, PUPIL_DARK_ARGB)
                val hue = if (pose.loveEyes) SculptCanvas.HEART_ARGB else GOLD_ARGB
                oval(gx, gy, 5.1f, height * 0.86f, 0.28f, orange)
                oval(gx, gy + 0.8f, 4.45f, height * 0.70f, 0.46f, hue)
                oval(gx, gy, 3.25f, height * 0.59f, 0.67f, PUPIL_DARK_ARGB)
                oval(gx + 0.9f * s, gy - 1.15f, 1.38f, 1.38f, 0.77f, WHITE_ARGB)
                oval(gx - 1.87f * s, gy + 1.26f, 0.69f, 0.76f, 0.82f, cream)
                stroke(eye(-6f, -6.4f), eye(5.9f, -4.25f), 1.65f, 0.77f, cream, gold)
                if (pose.angryEyes) stroke(eye(-5f, -4.8f), eye(5f, -1.6f), 1f, 1.4f, wine)
            }
            if (pose.cryEyes) {
                val tear = cheek(5f, 5f + sin(motion.phase), 14f)
                c.sph(tear.x, tear.y, tear.z, 2.4f, SculptCanvas.SKY_ARGB)
            }
        }
        stroke(beakRoot, beakTop, 1.6f, 1.25f, orange, cream)
        stroke(beakTop, hook, 1.32f, 0.24f, cream, ember)
        c.breath(pose, mouth.x, mouth.y, mouth.z, front.x, front.y, front.z)
    }
}
