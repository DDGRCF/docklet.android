package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Basis3
import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** 吻、鳃盖、胸鳍和尾鳍共用鱼身各截面的中心。侧摆从肩后开始，尾鳍沿着同一股水流继续弯曲。 */
internal class SculptKoi(private val c: Canvas, ch: PixelCharacter, private val pose: StackPose) {
    private companion object {
        val height = floatArrayOf(0f, 10f, 17f, 22f, 25f, 27f, 28f, 28f, 27f, 25f, 22f, 18f, 14f, 11f, 9f, 8f)
        val width = floatArrayOf(0f, 9f, 15f, 19.5f, 21f, 23f, 24f, 23f, 22f, 20f, 17f, 14f, 11f, 8f, 6f, 5f)
        // 红白与墨斑逐枚鳞片着色。分界不改变网格间距，转身时没有挤成一条线的鳞片。
        const val ROWS = 14
        val radial = FloatArray(ROWS + 1) { -cos(it * PI / ROWS).toFloat() }
        val lateral = FloatArray(ROWS + 1) { sin(it * PI / ROWS).toFloat() }
        val profile = Array(height.size) { i ->
            Array(ROWS + 1) { j ->
                val back = lateral[j]
                val taper = when (i) {
                    in 0..2, height.lastIndex -> 0f
                    3, 4 -> 4f
                    else -> if (j % 2 == 0) -2.1f else 2.1f
                }
                val shift = if (i <= 4 || j == 0 || j == ROWS) 0f else if (i % 2 == 0) 0.06f else -0.06f
                Vec3(back * taper, height[i] * (radial[j] + shift * back), width[i] * (back - shift * radial[j]))
            }
        }
    }

    /** 每个画布一组鱼身截面。鱼鳍按顺序绘制，共用两枚临时顶点。 */
    class Scratch {
        // 静止截面高度只在创建时写入，供 Rust 定位背鳍根部。
        val rig by lazy(LazyThreadSafetyMode.NONE) { FloatArray(265).also { height.copyInto(it, 32) } }
        val spine = Array(height.size) { Vec3() }
        val left = Array(profile.first().size) { Vec3() }
        val right = Array(profile.first().size) { Vec3() }
        val a = Vec3()
        val b = Vec3()
    }

    private val pearl = ch.paletteArgb[1]
    private val red = ch.paletteArgb[7]
    private val coral = ch.paletteArgb[5]
    private val peach = mix(pearl, coral, 0.35f)
    private val ink = ch.paletteArgb[10]
    private val shadow = mix(pearl, SculptCanvas.COOL_SH_ARGB, 0.40f)
    private val form = ch.form
    private val rig = c.koi.rig
    private val swim get() = rig[4]
    private val phase get() = rig[48]
    private val descent get() = rig[49]
    private val effort get() = rig[50]
    private val spine = c.koi.spine

    fun draw() {
        rig.curvePose(pose, form)
        NativeRig.solve(31, rig)
        for (i in spine.indices) {
            val at = 52 + i * 3
            spine[i].set(rig[at], rig[at + 1], rig[at + 2])
        }
        c.anchors.place(c, "body", spine[7].x, spine[7].y, spine[7].z)
        for (side in -1..1 step 2) flank(side)
        val p = spine.last()
        c.solidOval(p.x, p.y, p.z, 4f, height.last(), width.last(), pearl)
        face()
        dorsalFin()
        for (side in -1..1 step 2) {
            tailLobe(side)
            pectoral(side)
        }
    }

    /** 白地上三岛朱斑、一处肩墨、两处墨点。左右错落，斑块绕过背脊。 */
    private fun pigment(i: Int, j: Int, side: Int): Int {
        val row = j + if (side > 0 && j >= 4 && i % 2 == 0) 1 else 0
        return when (i) {
            2, 3 -> if (row < 5) red else pearl
            4 -> if (row < 7) red else pearl
            5 -> if (row < 3) red else if (row in 3..4) ink else pearl
            6 -> if (row in 2..4) ink else pearl
            7 -> if (row < 5 || row == 7) red else pearl
            8 -> if (row < 9) red else pearl
            9 -> if (row < 8) red else pearl
            10 -> if (row in 4..8) ink else if (row < 3) red else pearl
            11 -> if (row in 2..6 || row == 8 && side < 0) ink else pearl
            12 -> if (row in 1..3) ink else pearl
            13 -> if (row in 2..6) red else pearl
            14 -> if (row < 7) red else pearl
            15 -> if (row in 5..6) ink else if (row < 4) red else pearl
            else -> pearl
        }
    }

    private fun flank(side: Int) {
        var prev = c.koi.left
        var next = c.koi.right
        for (i in spine.indices) {
            val p = spine[i]
            val light = swim * (0.5f + 0.5f * cos(phase * 1.35f - i * 0.9f))
            for (j in next.indices) {
                val offset = profile[i][j]
                next[j].set(p.x + offset.x, p.y + offset.y, p.z + side * offset.z)
                if (i == 0 || j == 0) continue
                val color = pigment(i, j, side)
                val a = prev[j - 1]
                val b = next[j - 1]
                val d = next[j]
                val e = prev[j]
                val ny = (radial[j] + radial[j - 1]) * 0.5f
                val nz = (lateral[j] + lateral[j - 1]) * side * 0.5f
                val view = c.m22 * nz + c.m21 * ny
                val lower = (ny * 0.67f + 0.14f * descent).coerceIn(0f, 1f)
                val base = mix(color, if (color == pearl) shadow else ink, lower)
                if (i <= 4 || j >= ROWS - 1 || view < -0.24f) {
                    val upper = mix(color, WHITE_ARGB, if (j < 4) 0.21f else 0.04f)
                    c.quad(a.x, a.y, a.z, upper, b.x, b.y, b.z, upper,
                        d.x, d.y, d.z, base, e.x, e.y, e.z, base, flat = true)
                } else {
                    // 珠光沿鳞脊滑动。腹部压低明度，暗墨偏靛蓝，背部朱红在水中反射橘光。
                    val ridge = (1f - kotlin.math.abs(ny + 0.22f - 0.21f * c.m21) * 1.5f).coerceAtLeast(0f)
                    val highlight = ridge * (0.61f + 0.31f * light) * (1f - 0.58f * descent)
                    val gloss = when (color) {
                        ink -> 0xFF53648D.toInt()
                        red -> coral
                        else -> WHITE_ARGB
                    }
                    val root = mix(base, if (color == red) 0xFFA01738.toInt() else ink,
                        if (color == pearl) 0.14f else 0.27f)
                    val sheen = mix(base, gloss, 0.14f + highlight)
                    val lip = mix(gloss, WHITE_ARGB, 0.23f + 0.56f * highlight)
                    val raise = 0.35f + width[i] * 0.023f
                    c.scalePlate(b, d, e, a, 0f, raise * ny, raise * nz, root, sheen, lip, pearl = true)
                }
            }
            val swap = prev
            prev = next
            next = swap
        }
    }

    private fun face() {
        val p = spine[3]
        val lip = spine[0]
        c.anchors.place(c, "head", p.x, p.y - height[3], p.z)
        c.anchors.place(c, "mouth", lip.x, lip.y + 2f, lip.z)
        val gape = if (pose.surprisedMouth) 2f else 0.5f + 0.5f * sin(phase)
        c.line(lip.x, lip.y + 2f, lip.z - 3f, lip.x, lip.y + 2f, lip.z + 3f, 2.5f + gape, 2.5f + gape, coral)
        c.line(lip.x - 2.3f, lip.y + 2f, lip.z - 2.6f, lip.x - 2.3f, lip.y + 2f, lip.z + 2.6f,
            0.7f + gape, 0.7f + gape, ink)
        for (s in -1..1 step 2) {
            val z = p.z + s * (width[3] - 1f)
            // 眼睑和眼球共用稍朝向吻端的眼窝。眨眼只覆住角膜，不平移整只眼。
            val frame = Basis3(p.x - 1.7f, p.y - 4f, z, s * 0.91f, 0f, 0.4146f,
                0f, 1f, 0f, -0.4146f, 0f, s * 0.91f)
            c.anchors.place(c, if (s < 0) "eyeL" else "eyeR", frame.wx(0f, 0f, 4f),
                frame.wy(0f, 0f, 4f), frame.wz(0f, 0f, 4f))
            if (pose.blink || pose.rest > 0.8f) {
                c.localLine(frame, -5f, 0f, 1f, 0f, 1.7f, 2.4f, 1f, 1.5f, ink)
                c.localLine(frame, 0f, 1.7f, 2.4f, 5f, 0f, 1f, 1.5f, 1f, ink)
            } else {
                c.creatureEye(frame, 6.8f, 6.55f, SculptCanvas.GOLD_ARGB,
                    s * (pose.gazeX - 0.69f), -pose.gazeZ, 0.57f, glint = c.detail)
            }
            val g = spine[4]
            val pulse = sin(phase) * 0.7f
            val edge = g.z + s * (21f + pulse)
            c.line(g.x, g.y - 9f, g.z + s * 19f, g.x + 4f, g.y - 2f, edge, 0.65f, 1f, coral)
            c.line(g.x + 4f, g.y - 2f, edge, g.x + 4f, g.y + 6f, edge, 1f, 1.25f, coral)
            c.line(g.x + 4f, g.y + 6f, edge, g.x - 2f, g.y + 14f, g.z + s * 17f, 1.25f, 0.6f, coral)
            // 鳃盖的薄金边和后方深槽随呼吸一起张合。
            c.line(g.x + 5.3f, g.y - 5f, edge, g.x + 5.7f, g.y + 5f, edge, 0.23f, 1f,
                0xFFA44738.toInt(), coral)
            c.line(g.x - 1.2f, g.y - 7.5f, edge, g.x + 2.7f, g.y + 3f, edge + s * 0.2f, 0.48f, 0.89f,
                pearl, SculptCanvas.CREAM_ARGB, flat = true)
            // 两对口须分别从吻侧和口角生出，后须较长，末端沿水流向外飘。
            val wave = sin(phase - s) * 2.8f * effort
            val corner = lip.z + s * 4.6f
            val mid = lip.z + s * 14f
            c.line(lip.x, lip.y + 3f, corner, lip.x + 1f, lip.y + 9f, mid, 1.19f, 0.84f, coral)
            c.line(lip.x + 1f, lip.y + 9f, mid, lip.x + 6f, lip.y + 14f, mid + s * 3.7f,
                0.84f, 0.62f, coral, peach)
            c.line(lip.x + 6f, lip.y + 14f, mid + s * 3.7f, p.x, p.y + 16f + wave, z + s * 5f,
                0.62f, 0.24f, peach, pearl)
            c.line(lip.x + 1f, lip.y + 0.9f, corner, lip.x + 6f, lip.y + 4f + wave * 0.32f,
                mid + s * 1.9f, 0.91f, 0.31f, coral, peach)
        }
    }

    private fun dorsalFin() {
        val edge = c.koi.a
        for (k in 0..8) {
            val i = k + 5
            val p = spine[i]
            val at = 100 + k * 3
            val x = rig[at]
            val y = rig[at + 1]
            val z = rig[at + 2]
            if (k > 0) {
                val prev = spine[i - 1]
                c.quad(prev.x, prev.y - height[i - 1], prev.z, red, p.x, p.y - height[i], p.z, coral,
                    x, y, z, pearl, edge.x, edge.y, edge.z, coral, alpha = 0.9f)
            }
            c.line(p.x, p.y - height[i] + 0.45f, p.z, x, y, z, 0.91f, 0.37f, red, pearl)
            edge.set(x, y, z)
        }
    }

    // 每根鳍条有根、中段和梢，末梢晚于尾柄转向。两叶在最短的中央鳍条处相接。
    private fun tailLobe(side: Int) {
        val p = spine.last()
        val bend = rig[51]
        val start = if (side < 0) 133 else 133 + 11 * 6
        val mid = c.koi.a
        val tip = c.koi.b
        for (k in 0..10) {
            val at = start + k * 6
            val mx = rig[at]
            val my = rig[at + 1]
            val mz = rig[at + 2]
            val x = rig[at + 3]
            val y = rig[at + 4]
            val z = rig[at + 5]
            if (k > 0) {
                val edge = if (k >= 9) red else mix(pearl, coral, 0.27f)
                val vane = if (k > 7) red else coral
                c.tri(p.x, p.y, p.z, red, mid.x, mid.y, mid.z, vane, mx, my, mz, coral, alpha = 0.94f)
                c.quad(mid.x, mid.y, mid.z, vane, mx, my, mz, coral, x, y, z, edge, tip.x, tip.y, tip.z, edge, alpha = 0.84f)
                if (k % 2 == 0) {
                    c.line(mx, my, mz, (x + tip.x) * 0.5f, (y + tip.y) * 0.5f, (z + tip.z) * 0.5f,
                        0.52f, 0.24f, peach, pearl, flat = true)
                }
            }
            c.line(p.x, p.y, p.z, mx, my, mz, 0.73f, 0.48f, red, peach, flat = true)
            c.line(mx, my, mz, x, y, z, 0.54f, 0.29f, peach, WHITE_ARGB, flat = true)
            if (form.crest > 0f && k in 8..10) {
                val ribbon = form.crest * (k - 7)
                c.line(x, y, z, x + 3f * ribbon, y + side * ribbon * 4f, z + bend * form.crest,
                    0.88f * ribbon, 0.23f * ribbon, coral, pearl)
            }
            mid.set(mx, my, mz)
            tip.set(x, y, z)
        }
    }

    private fun pectoral(side: Int) {
        val p = spine[5]
        val z = p.z + side * 19f
        val at = if (side < 0) 127 else 130
        val x = rig[at]
        val y = rig[at + 1]
        val tipZ = rig[at + 2]
        c.anchors.place(c, if (side < 0) "pawL" else "pawR", x, y, tipZ)
        val prev = c.koi.a
        for (k in 0..6) {
            val u = (k - 3) / 3f
            val tx = x + 13f * u - 8f * u * u
            val ty = y - 11f * u - 7f * u * u
            val tz = tipZ - side * u * u * 7f
            if (k > 0) {
                c.tri(p.x, p.y + 9f, z, red, prev.x, prev.y, prev.z, coral, tx, ty, tz, pearl, alpha = 0.91f)
            }
            c.line(p.x, p.y + 9f, z, tx, ty, tz, 1.05f, 0.34f, coral, pearl, flat = true)
            prev.set(tx, ty, tz)
        }
    }
}
