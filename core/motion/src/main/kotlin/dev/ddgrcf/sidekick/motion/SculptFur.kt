package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.FigurineDynamics.*
import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.CREAM_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.PUPIL_DARK_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.*

/** 沿局部骨架缝合椭圆截面。宽轴在 XY 平面内跟随骨架，纵深轴保留侧视厚度。 */
internal object SculptFur {
    private const val SIDES = 32
    private val horizontal = FloatArray(SIDES) { sin(it * 2f * PI.toFloat() / SIDES) }
    private val depth = FloatArray(SIDES) { cos(it * 2f * PI.toFloat() / SIDES) }

    private const val MANE_STEPS = 80
    private val maneAngle = FloatArray(MANE_STEPS) { it * (2f * PI.toFloat() / MANE_STEPS) }
    private val maneX = FloatArray(MANE_STEPS) { sin(maneAngle[it]) }
    private val maneY = FloatArray(MANE_STEPS) { -cos(maneAngle[it]) }
    private val ridge = FloatArray(MANE_STEPS) { (1f - cos(16f * maneAngle[it])) * 0.5f }
    private val flare = FloatArray(MANE_STEPS) {
        51f + 7f * ridge[it] + 2.5f * sin(7f * maneAngle[it]) + 2f * cos(5f * maneAngle[it])
    }

    private fun Canvas.band(
        x: Float, y: Float, z: Float, w: Float, h: Float, d: Float, base: Int,
        tx: Float, ty: Float, tz: Float, tw: Float, th: Float, td: Float, tip: Int,
        bib: Int = base, front: Int = tip, stride: Int = 1,
    ) {
        var i = 0
        while (i < SIDES) {
            val j = (i + stride) % SIDES
            val u = horizontal[i]; val v = depth[i]
            val a = horizontal[j]; val b = depth[j]
            val mid = v + b
            val ca = if (mid > 1.44f) bib else base
            val cb = if (mid > 1.44f) front else tip
            quad(x + w * u, y + h * u, z + d * v, ca, x + w * a, y + h * a, z + d * b, ca,
                tx + tw * a, ty + th * a, tz + td * b, cb, tx + tw * u, ty + th * u, tz + td * v, cb)
            i += stride
        }
    }

    /** 一束弧形披毛。根部嵌进皮毛，左右两片从脊线渐收，末端翘起。 */
    private fun Canvas.lock(
        x: Float, y: Float, z: Float, tx: Float, ty: Float, tz: Float,
        width: Float, curve: Float, root: Int, tip: Int,
    ) {
        val dx = tx - x
        val dy = ty - y
        val dz = tz - z
        val inv = 1f / max(0.01f, hypot(dx, dy))
        val nx = -dy * inv
        val ny = dx * inv
        val hx = x + dx * 0.44f + nx * curve
        val hy = y + dy * 0.44f + ny * curve
        val hz = z + dz * 0.44f + width * 0.74f
        val rise = width * 0.53f
        val glint = mix(tip, WHITE_ARGB, 0.3f)
        val core = mix(root, tip, 0.72f)
        val edge = mix(root, OUTLINE_ARGB, 0.18f)
        for (s in -1..1 step 2) {
            val u = s * width * nx
            val v = s * width * ny
            val color = if (s * nx < 0f) core else edge
            quad(x, y, z + rise, root,
                x + u * 0.7f, y + v * 0.7f, z, root,
                hx + u, hy + v, hz, color,
                hx, hy, hz + rise, glint)
            tri(hx, hy, hz + rise, glint, hx + u, hy + v, hz, color, tx, ty, tz, tip)
        }
    }

    /** 狮鬃沿整圈连续起伏。毛峰、前缘和后枕错开，背面也有毛束走向。 */
    fun mane(c: Canvas, ch: PixelCharacter, p: StackPose, y: Float) {
        val amber = ch.paletteArgb[7]
        val root = ch.paletteArgb[8]
        val light = mix(amber, GOLD_ARGB, 0.56f)
        val low = mix(root, OUTLINE_ARGB, 0.30f)
        val loose = p.resting(1f + p.excitement * 1.8f + abs(p.depth), 0.35f)
        val sway = p.earLag * 4f + p.balanceX * 3f
        // 后枕覆盖螺旋状的内鬃，外圈长鬃从它下方翻出。
        c.solidOval(0f, y, -25f, 36f, 29f, 13f, root)
        for (j in 0..2) {
            val radius = 0.2f + j * 0.265f
            val step = 8 - 2 * j
            for (i in 0 until MANE_STEPS step step) {
                val k = (i + j) % MANE_STEPS
                val u = maneX[k]; val v = maneY[k]
                val d = sqrt(1f - radius * radius)
                val curl = 5.7f + j * 1.4f + ridge[k]
                val x = 36f * u * radius; val yy = y + 29f * v * radius
                val start = -25f - 13f * d
                c.furLock(x, yy, start, x + u * 10f - v * curl, yy + v * 8f + u * curl,
                    start + 2.6f * j - 1.5f, u * radius, v * radius, -d,
                    4.6f + j * 0.75f, low, if (j == 2) amber else root, k + 29 * j)
            }
        }
        var ax = 0f; var ay = 0f; var bx = 0f; var by = 0f; var bz = 0f
        var cx = 0f; var cy = 0f; var dx = 0f; var dy = 0f; var dz = 0f
        var old = amber
        for (i in 0..MANE_STEPS) {
            val k = i % MANE_STEPS
            val u = maneX[k]; val v = maneY[k]
            val tuft = ridge[k]
            // 揉耳只牵动同侧耳根周围的一圈鬃毛。
            val nearEar = max(0f, (abs(u) - v) * 0.7f).let { it * it * it * it }
            val pull = c.headRig.lift(if (u < 0f) -1 else 1)
            val wave = sin(p.animSec * 3.6f - 3f * maneAngle[k]) * loose + nearEar * pull * 0.32f
            val r = flare[k] + wave + ch.form.softness * (5f + 6f * tuft)
            val ex = u * 32f; val ey = y + v * 25f
            val fx = u * 44f - v * 4f + sway * 0.35f
            val fy = y + v * 35f + u * 3f
            val fz = 6f + 8f * tuft + wave * 0.6f - p.depth * 4f
            val gx = u * r - v * 9f + sway
            val gy = y + v * r * 0.83f + u * 7f + p.depth * 3f
            val hx = u * 39f - v * 3f + sway * 0.4f
            val hy = y + v * 33f + u * 3f
            val hz = -27f - tuft * 4f
            val col = mix(root, light, tuft * 0.83f)
            if (i > 0) with(c) {
                quad(ax, ay, 6f, root, ex, ey, 6f, root, fx, fy, fz, col, bx, by, bz, old)
                quad(bx, by, bz, old, fx, fy, fz, col, gx, gy, -10f, amber, cx, cy, -10f, amber)
                quad(cx, cy, -10f, amber, gx, gy, -10f, amber, hx, hy, hz, root, dx, dy, dz, root)
                tri(dx, dy, dz, root, hx, hy, hz, root, 0f, y, -35f, low)
                if (i % 5 == 3) {
                    lock(ex, ey, 12f, gx - v * 6f, gy + u * 5f, -6f, 5.4f, -2.7f, root, light)
                    lock(fx, fy, fz, gx + v, gy - u * 0.5f, -6f, 2.3f, 1.5f, amber, light)
                    line(hx, hy, hz, u * 17f, y + v * 17f, -33f, 1.7f, 0.19f,
                        amber, low, rimStrength = 0.06f)
                }
            }
            ax = ex; ay = ey; bx = fx; by = fy; bz = fz; cx = gx; cy = gy
            dx = hx; dy = hy; dz = hz; old = col
        }
    }

    /** 额前的长鬃与后枕相连，毛尖随惯性沿眉弓拂动。 */
    fun forelock(c: Canvas, ch: PixelCharacter, p: StackPose, y: Float) {
        val root = ch.paletteArgb[7]
        val honey = mix(root, GOLD_ARGB, 0.62f)
        val sway = p.earLag * 3f + sin(p.animSec * 2.6f)
        for (i in -1..1) with(c) {
            val x = i * 11f
            val tip = x + 2f + sway
            val ty = y - 17f - abs(i) * 4f + 2f * p.depth
            val shade = if (i == 0) honey else mix(root, honey, 0.58f)
            band(x - 6f, y - 39f, 3f, 6f, 0f, 5f, root,
                x, y - 31f, 17f, 9f, 0f, 7f, shade, stride = 2)
            band(x, y - 31f, 17f, 9f, 0f, 7f, shade,
                tip + 2f, y - 26f, 24f, 7f, 0f, 5f, shade, stride = 2)
            band(tip + 2f, y - 26f, 24f, 7f, 0f, 5f, shade,
                tip - 3f, ty, 31f, 0f, 0f, 0f, root, stride = 2)
            lock(x - 4f, y - 35f, 16f, tip - 2f, ty - 1f, 31.5f, 2.4f, -2f, root, honey)
            line(x + 0.5f, y - 30f, 25f, tip, ty - 2f, 31f, 0.74f, 0.18f, honey, mix(honey, WHITE_ARGB, 0.45f))

        }
    }

    /** 九尾狐头部沿颅顶、眉弓、颧骨收至下颌。 */
    fun face(c: Canvas, ch: PixelCharacter, y: Float, scale: Float, z: Float) {
        val pal = ch.paletteArgb
        val base = pal[1]
        val cream = WHITE_ARGB
        val high = mix(base, pal[2], 0.56f)
        val jaw = mix(cream, pal[4], 0.22f)
        val brow = 33f * scale
        val cheek = 41f * scale
        val chin = 20f * scale
        with(c) {
            band(0f, y - 33 * scale, z, 0f, 0f, 0f, high, 0f, y - 27 * scale, z, 23 * scale, 0f, 19 * scale, high)
            band(0f, y - 27 * scale, z, 23 * scale, 0f, 19 * scale, high, 0f, y - 12 * scale, z, brow, 0f, 30 * scale, base)
            band(0f, y - 12 * scale, z, brow, 0f, 30 * scale, base, 0f, y + 5 * scale, z, cheek, 0f, 33 * scale, base)
            band(0f, y + 5 * scale, z, cheek, 0f, 33 * scale, base, 0f, y + 15 * scale, z, cheek * 0.93f, 0f, 32 * scale, high, base, cream)
            band(0f, y + 15 * scale, z, cheek * 0.93f, 0f, 32 * scale, high, 0f, y + 25 * scale, z, chin, 0f, 23 * scale, jaw, cream, cream)
            band(0f, y + 25 * scale, z, chin, 0f, 23 * scale, jaw, 0f, y + 30 * scale, z, 0f, 0f, 0f, jaw)
            for (s in -1..1 step 2) for (i in 0..1) {
                val yy = y + (6 + 9 * i) * scale
                val x = s * (50 - 6 * i) * scale
                val edge = if (i == 0) high else cream
                band(s * 26 * scale, yy, z, 0f, 9 * scale, 15 * scale, edge,
                    x, yy + (6 * i - 2) * scale, z - 3 * scale, 0f, 0f, 0f, edge, stride = 2)
            }
        }
    }

    /** 短毛从眉骨向外伏贴，耳根由颈侧较长的毛束接续。 */
    fun ruff(c: Canvas, ch: PixelCharacter, model: FigurineDynamics, p: StackPose, y: Float) {
        val pal = ch.paletteArgb
        val rabbit = model == BUNNY
        val base = if (rabbit) WHITE_ARGB else pal[1]
        val high = mix(base, pal[2], if (rabbit) 0.21f else 0.7f)
        val cream = if (rabbit) WHITE_ARGB else pal[9]
        val pale = mix(cream, WHITE_ARGB, 0.6f)
        val dog = model == DOG || rabbit
        val cat = model == CAT
        val fox = model == FOX
        val tiger = model == TIGER
        val flow = p.earLag * 1.6f + p.balanceX * 1.4f
        val side = if (fox) 45f else if (cat || tiger) 40f else 36f
        for (s in -1..1 step 2) with(c) {
            val lean = s * flow
            if (!dog && model != LION) {
                lock(s * 29f, y + 2f, 20f, s * (side + 3f), y + 4f + lean, 7f,
                    3.2f, s * 1.7f, pal[1], high)
                lock(s * 24f, y + 8f, 26f, s * (side + 1f), y + 15f + lean, 12f,
                    4.5f, s * 2.3f, pal[1], high)
            }
            val outer = if (dog) 33f else side
            val extend = ch.form.softness * 4.5f
            for (k in 0..4) {
                val a = k * 0.25f
                val x = s * (25f - 14f * a)
                val start = y + 12f + a * 8.5f
                val z = model.browDepth(x, start - y) + 0.28f
                val w = 2.9f + (k % 2) * 0.85f
                val tx = s * (outer + extend - 15f * a * a + (k % 2) * 1.9f)
                val ty = y + 18f + 9f * a + lean
                furLock(x, start, z, tx, ty, 13f + a * 4f, s * (1f - 0.64f * a),
                    0.18f + a * 0.34f, 0.72f + a * 0.21f, w, cream, pale, s * 13 + k)
            }
            // 头顶至耳前的毛流，避免日常表情和成年冠饰的范围。
            if (model != LION) {
                val x0 = if (fox) 17f else 19f
                for (i in 0..2) {
                    val x = x0 + i * 2.8f
                    val py = y - 19f + i * 3.7f
                    val z = 22f - i * 0.45f
                    val tip = if (tiger || cat) mix(pal[8], pal[1], 0.55f) else if (rabbit) WHITE_ARGB else pal[2]
                    lock(s * x, py, z, s * (x + 9f), py - 4f + lean, z - 8f,
                        1.7f, s * 0.66f, high, tip)
                }
            }
            if (tiger || cat) {
                for (k in 0..2) {
                    val u = 0.18f + k * 0.29f
                    val x0 = s * sin(u) * 34f
                    val z0 = 2f - cos(u) * 28.6f
                    val xx = s * sin(u + 0.13f) * 40f
                    val zz = 2f - cos(u + 0.13f) * 34f
                    val dark = mix(pal[8], base, if (tiger) 0.12f else 0.3f)
                    furLock(x0, y - 16f + k * 3f, z0, xx,
                        y + 7f + k * 1.4f, zz, s * sin(u), 0f, -cos(u), 3.35f, dark, pal[8], k)
                    furLock(s * 8f, y - 15f + k * 7.2f, -24f,
                        s * 6f, y - 8f + k * 7.5f, -26f, s * 0.6f, 0f, -1f, 2.2f,
                        dark, pal[8], k + 2)
                }
            }
        }
        if (model != LION) {
            val off = when (model) { DOG -> 5f; FOX -> -2.5f; else -> 0f }
            val root = if (fox) pal[1] else high
            val tip = if (cat || tiger) pal[8] else if (rabbit) WHITE_ARGB else pal[2]
            c.lock(-10f, y - 28f, 7f, off - 2f + flow, y - 37f, -1f, 4.8f, 1.6f, root, tip)
            c.lock(-5f, y - 29.5f, 9f, off + 9f + flow, y - 35f, 2f, 4.25f, 1.5f, root, high)
            c.lock(3.5f, y - 30f, 11f, off + 16.5f + flow, y - 31f, 1f, 3.25f, 1.2f, root, high)
        }
    }

    // 从耳窝内侧绕过耳缘、耳背，再回到耳窝。猫、狐在下段最宽，兔耳在上段最宽。
    private val earX = floatArrayOf(0f, 0.42f, 0.62f, 0.80f, 1f, 0.77f, 0.42f, 0f,
        -0.42f, -0.77f, -1f, -0.80f, -0.62f, -0.42f, 0f)
    private val earZ = floatArrayOf(0.31f, 0.47f, 0.82f, 0.80f, 0.12f, -0.69f, -0.94f, -1f,
        -0.94f, -0.69f, 0.12f, 0.80f, 0.82f, 0.47f, 0.31f)
    private val earLevels = floatArrayOf(0f, 0.10f, 0.28f, 0.5f, 0.74f, 0.9f, 0.97f, 1f)
    private val catWidth = floatArrayOf(0f, 13.7f, 13.3f, 11.1f, 7.5f, 4.5f, 2.45f, 0f)
    private val foxWidth = floatArrayOf(0f, 13.1f, 13.2f, 10.9f, 6.8f, 3.2f, 1.48f, 0f)
    private val bunnyWidth = floatArrayOf(0f, 7.1f, 9.2f, 10.8f, 11.2f, 8.8f, 4.9f, 0f)

    private fun Canvas.pinna(model: FigurineDynamics, ear: RigChain, s: Int, fur: Int, lining: Int, edge: Int) {
        val bunny = model == BUNNY
        val widths = when (model) { BUNNY -> bunnyWidth; FOX -> foxWidth; else -> catWidth }
        val lip = mix(fur, WHITE_ARGB, if (bunny) 0.1f else 0.38f)
        val pink = mix(lining, WHITE_ARGB, if (bunny) 0.28f else 0.18f)
        val shade = mix(pink, if (model == FOX) fur else 0xFFB75A73.toInt(), 0.38f)
        val tilt = ((ear.x - ear.rootX) * 0.34f / max(9f, ear.rootY - ear.y)).coerceIn(-0.3f, 0.3f)
        val turn = s * if (bunny) 0.13f else 0.26f
        var x = ear.rootX; var y = ear.rootY; var z = ear.rootZ
        var w = 0f; var d = 0f
        for (k in 1..earLevels.lastIndex) {
            val u = earLevels[k] * 2f - 1f
            fun center(root: Float, middle: Float, tip: Float) =
                middle + if (u < 0f) (middle - root) * u else (tip - middle) * u
            val tx = center(ear.rootX, ear.midX, ear.x)
            val ty = center(ear.rootY, ear.midY, ear.y)
            val tz = center(ear.rootZ, ear.midZ, ear.z)
            val tw = widths[k]
            val td = tw * (if (bunny) 0.59f else 0.76f)
            val shell = if (k < 5) fur else mix(fur, edge, (k - 4) * 0.34f)
            for (i in 0 until earX.lastIndex) {
                val j = i + 1
                val a = earX[i]; val b = earX[j]
                val h = earZ[i]; val l = earZ[j]
                val tint = when (min(i, earX.lastIndex - j)) {
                    0 -> pink
                    1 -> shade
                    2 -> lip
                    else -> shell
                }
                val ca = if (k <= 2) fur else tint
                val cb = if (k == 1 || k >= 6) shell else tint
                quad(x + w * a, y + w * a * tilt, z + d * h - w * a * turn, ca,
                    x + w * b, y + w * b * tilt, z + d * l - w * b * turn, ca,
                    tx + tw * b, ty + tw * b * tilt, tz + td * l - tw * b * turn, cb,
                    tx + tw * a, ty + tw * a * tilt, tz + td * h - tw * a * turn, cb)
            }
            x = tx; y = ty; z = tz; w = tw; d = td
        }
        // 短绒止于耳窝下部，随中段折叠，不穿出耳背。
        for (i in -1..1) {
            val a = i * 2.15f
            val x0 = ear.midX + a
            val z0 = ear.midZ + (if (bunny) 2.5f else 3.7f) - a * turn
            lock(x0 - s * 1.3f, ear.midY + 6f, z0,
                x0 + s * 1.25f, ear.midY - 4.2f + abs(i) * 2.8f, z0 + 0.55f,
                1.72f, -s * 0.5f, pink, mix(pink, WHITE_ARGB, 0.72f))
        }
    }

    /** 耳背、耳缘和凹入的耳腔共同随耳根偏转。 */
    fun ears(c: Canvas, ch: PixelCharacter, model: FigurineDynamics, p: StackPose, y: Float) {
        val spirit = model == NINE_TAIL_FOX
        val bunny = model == BUNNY
        val fox = model == FOX
        val pal = ch.paletteArgb
        val root = if (bunny) WHITE_ARGB else pal[1]
        val rim = if (fox) pal[8] else if (spirit) pal[7] else pal[2]
        val lining = if (fox) CREAM_ARGB else if (spirit) pal[9] else pal[7]
        if (spirit) {
            c.limb.prepare(ch, p, model.ordinal, c.headRig)
            c.limb.data[33] = y
            NativeRig.solve(17, c.limb.data)
        }
        for (s in -1..1 step 2) with(c) {
            part = s.toByte()
            val ear = limb.ear(s)
            val x = ear.rootX; val baseY = ear.rootY; val z = ear.rootZ
            val mx = ear.midX; val my = ear.midY; val mz = ear.midZ
            val tx = ear.x; val ty = ear.y; val tz = ear.z
            val wt = when (model) { BUNNY -> bunnyWidth[3]; CAT -> catWidth[3]; FOX -> foxWidth[3]; else -> 10f * 0.69f }
            val light = mix(lining, WHITE_ARGB, 0.64f)
            if (spirit) {
                val w = 10f
                band(x, baseY, z, w, 0f, 10f, root, mx, my, mz, wt, 0f, 7f, root, root, lining, stride = 2)
                val ex = tx - (tx - mx) * 0.16f; val ey = ty - (ty - my) * 0.16f
                band(mx, my, mz, wt, 0f, 7f, root, ex, ey, tz, 3f, 0f, 4f, rim, lining, lining, stride = 2)
                band(ex, ey, tz, 3f, 0f, 4f, rim, tx, ty, tz, 0f, 0f, 0f, rim, stride = 2)
                line(x, baseY - 3f, z + 9f, mx, my, mz + 7f, w * 0.34f, wt * 0.49f, lining, flat = true)
                line(mx, my, mz + 7f, ex, ey + 2f, tz + 4f, wt * 0.49f, 0.8f, lining, flat = true)
                line(mx - s * wt * 0.28f, my, mz + 11f, ex, ey + 3f, tz + 5f,
                    1.14f, 0.34f, light, lining, flat = true)
                for (i in 0..1) {
                    val u = mx + s * (i - 0.5f) * wt * 0.40f
                    tri(u - 2.4f, my + 7f, mz + 11f, root, u + 2.4f, my + 7f, mz + 11f, light,
                        u + s * 2.6f, my - 4f - 4f * i, mz + 12f, light)
                }
            } else pinna(model, ear, s, root, lining, rim)
            val tuft = ch.form.crest
            if (tuft > 0f) {
                featherBlade(mx + s * wt * 0.72f, my + 3f, mz, mx + s * (wt + tuft * 9f),
                    my - 18f * tuft, mz + 2f, 5f * tuft, root, light)
                jewel(mx, my + 2f, mz + 13f, 3.6f * tuft, 5f * tuft, ch.paletteArgb[7])
            }
            anchors.place(this, if (s < 0) "earL" else "earR", tx, ty, tz)
            part = 0
        }
    }

    /** 九尾狐的颈部较长，胸廓前倾以平衡九条尾巴。 */
    fun body(c: Canvas, ch: PixelCharacter, p: StackPose, y: Float) {
        val pal = ch.paletteArgb
        val fur = pal[1]; val dark = pal[4]
        val bib = pal[2]
        val w = 3f * ch.form.strength + 19f
        val top = 11f
        val mid = 6f + p.balanceY * 2f
        val x = p.balanceX * 2f
        val puff = p.resting(1.2f, 1.8f) * sin(p.animSec * 2.4f)
        with(c) {
            band(x, y + top - 6f, mid, 0f, 0f, 0f, dark, x, y + top + 4f, mid, w * 0.72f, 0f, 15f, dark)
            band(x, y + top + 4f, mid, w * 0.72f, 0f, 15f, dark, x, y + 21f, mid, w, 0f, 21f + puff, fur, dark, bib)
            band(x, y + 21f, mid, w, 0f, 21f + puff, fur, 0f, y + 38f, 0f, w + 3f, 0f, 23f, fur, bib, bib)
            band(0f, y + 38f, 0f, w + 3f, 0f, 23f, fur, 0f, y + 49f, 0f, w - 3f, 0f, 18f, dark, bib, bib)
            band(0f, y + 49f, 0f, w - 3f, 0f, 18f, dark, 0f, y + 54f, 0f, 0f, 0f, 0f, dark, bib, dark)
            // 两层胸毛随呼吸贴合胸廓，每束的两侧共享一条凸起的脊。
            val edge = mix(bib, dark, 0.34f)
            val tip = mix(bib, WHITE_ARGB, 0.62f)
            for (i in 0..1) {
                val row = y + 27f - i * 9f
                val z = 24f + i * 2f + (mid + puff) * (0.32f + i * 0.48f)
                for (k in -1..1) {
                    val u = x + k * (8f + i * 2f)
                    val v = row - abs(k) * 3f
                    val depth = z - abs(k) * 2f
                    for (s in -1..1 step 2) {
                        tri(u, v, depth + 1.8f, tip, u + s * 6f, v - 2f, depth - 2f,
                            if (s == 1) edge else bib, u - k * 2f, v + 12f, depth + 0.6f, edge)
                    }
                }
            }
        }
    }

    private const val TAIL_STRIDE = 14 * 4
    private const val TAIL_SIZE = 44 + TAIL_STRIDE
    const val FOX_SIZE = 55 + 9 * TAIL_STRIDE

    /** 毛束沿切线渐收，尾尖的色带与根部在同一曲面上。 */
    fun tail(c: Canvas, p: StackPose, x: Float, y: Float, z: Float,
             tx: Float, ty: Float, tz: Float, archX: Float, archY: Float,
             width: Float, base: Int, tip: Int, phase: Float, trail: Float,
             striped: Boolean = false, end: Vec3? = null) {
        val rig = c.furTail
        rig.curvePose(p)
        rig[32] = x
        rig[33] = y
        rig[34] = z
        rig[35] = tx
        rig[36] = ty
        rig[37] = tz
        rig[38] = archX
        rig[39] = archY
        rig[40] = width
        rig[41] = phase
        rig[42] = trail
        rig[43] = if (striped) 1f else 0f
        NativeRig.solve(35, rig, TAIL_SIZE)
        drawTail(c, 44, base, tip, striped, end)
    }

    fun foxTail(c: Canvas, index: Int, base: Int, tip: Int, end: Vec3?) {
        drawTail(c, 55 + index * TAIL_STRIDE, base, tip, striped = false, end = end)
    }

    private fun drawTail(c: Canvas, start: Int, base: Int, tip: Int, striped: Boolean, end: Vec3? = null) {
        val rig = c.furTail
        var ax = rig[start]
        var ay = rig[start + 1]
        var az = rig[start + 2]
        var wx = 0f; var wy = 0f; var d = 0f
        var previous = base
        val half = mix(base, OUTLINE_ARGB, 0.20f)
        for (i in 1..13) {
            val at = start + i * 4
            val bx = rig[at]
            val by = rig[at + 1]
            val bz = rig[at + 2]
            val r = rig[at + 3]
            val k = r / hypot(bx - ax, by - ay).coerceAtLeast(0.1f)
            val vx = (ay - by) * k; val vy = (bx - ax) * k
            val col = when {
                striped -> if (i % 4 < 2 || i > 10) tip else base
                i <= 7 -> mix(half, base, i * 0.12f)
                else -> mix(base, tip, (i - 7) * 0.24f)
            }
            c.band(ax, ay, az, wx, wy, d, previous, bx, by, bz, vx, vy, r * 0.89f, col,
                mix(previous, WHITE_ARGB, 0.15f), mix(col, WHITE_ARGB, 0.15f), stride = 2)
            if (!striped && i in 7..12) for (s in -1..1 step 2) {
                val light = mix(col, WHITE_ARGB, 0.6f)
                c.line(ax + s * wx * 0.41f, ay + s * wy * 0.41f, az + d * 0.92f,
                    bx + s * vx * 0.41f, by + s * vy * 0.41f, bz + r * 0.82f,
                    d * 0.062f, r * 0.055f, previous, light, flat = true)
            }
            if (!striped && i in 5..11 && i % 2 == 1) {
                // 弧长和指向取自相邻骨节，正反面都能读出覆毛的方向。
                for (s in -1..1 step 2) {
                    val u = s * 0.76f
                    val tx = bx + (bx - ax) * 1.38f + vx * u * 1.25f
                    val ty = by + (by - ay) * 1.38f + vy * u * 1.25f
                    val tz = bz + (bz - az) * 1.38f
                    val glint = mix(col, tip, 0.36f)
                    val size = r * 0.21f
                    c.lock(ax + wx * u, ay + wy * u, az + d * 0.63f,
                        tx, ty, tz + r * 0.58f, size, s * size * 0.51f, previous, glint)
                    c.line(ax + wx * u, ay + wy * u, az - d * 0.58f,
                        tx, ty, tz - r * 0.46f, size, 0.12f, col, glint)
                }
            }
            if (!striped && i == 9) {
                for (s in -1..1 step 2) {
                    c.tri(ax + s * wx * 0.8f, ay + s * wy * 0.8f, az + d * 0.5f, tip,
                        bx + s * vx * 0.24f, by + s * vy * 0.24f, bz + r * 0.95f, tip,
                        ax + (ax - bx) * 2f, ay + (ay - by) * 2f, az + d * 1.4f, base, flat = true)
                }
            }
            ax = bx; ay = by; az = bz; wx = vx; wy = vy; d = r * 0.89f; previous = col
        }
        end?.set(ax, ay, az)
    }

    fun lionTail(c: Canvas, ch: PixelCharacter, p: StackPose, y: Float) = with(c) {
        val fur = ch.paletteArgb[1]
        val root = ch.paletteArgb[8]; val tip = ch.paletteArgb[7]
        val rig = c.furTail
        rig.curvePose(p)
        rig[32] = y
        NativeRig.solve(37, rig, 37)
        val tx = rig[33]
        val ty = rig[34]
        val tz = rig[35]
        val sway = rig[36]
        line(12f, y + 36f, -16f, 38f, y + 31f, -20f, 4.2f, 3.4f, fur)
        line(38f, y + 31f, -20f, tx, ty, tz, 3.4f, 2.8f, fur)
        band(tx, ty, tz, 2f, 2f, 3f, root, tx + 6f, ty - 6f, tz, 6f, 4f, 7f, root)
        band(tx + 6f, ty - 6f, tz, 6f, 4f, 7f, root,
            tx + 11f, ty - 16f + sway * 0.5f, tz, 0f, 0f, 0f, tip)
    }

    fun wag(c: Canvas, ch: PixelCharacter, model: FigurineDynamics, p: StackPose, y: Float) {
        val rig = c.furTail
        rig.curvePose(p, ch.form)
        rig[32] = y
        rig[33] = when (model) {
            DOG -> 0f
            FOX -> 1f
            CAT -> 2f
            else -> 3f
        }
        NativeRig.solve(36, rig, TAIL_SIZE)
        val striped = model != DOG && model != FOX
        drawTail(c, 44, ch.paletteArgb[1], ch.paletteArgb[if (striped) 8 else 9], striped)
    }

    fun dogEars(c: Canvas, ch: PixelCharacter) {
        for (s in -1..1 step 2) with(c) {
            val ear = ch.paletteArgb[8]
            val hi = mix(ear, ch.paletteArgb[2], 0.38f)
            val joint = limb.ear(s)
            val bx = joint.rootX; val by = joint.rootY; val bz = joint.rootZ
            val x = joint.x; val ey = joint.y; val z = joint.z
            val mx = joint.midX; val my = joint.midY; val mz = joint.midZ
            val hx = (bx + mx) * 0.5f + s * 2.5f
            val hy = (by + my) * 0.5f; val hz = (bz + mz) * 0.5f
            val lx = (mx + x) * 0.5f + s * 1.15f
            val ly = (my + ey) * 0.5f; val lz = (mz + z) * 0.5f + 0.8f
            part = s.toByte()
            // 翻折处包住颅骨，耳垂沿中段向外鼓起，末端卷回面颊。
            band(bx - s * 7f, by - 5f, bz, 0f, 0f, 0f, hi,
                bx, by, bz, 9.8f, s * 2.2f, 9.8f, hi, stride = 2)
            band(bx, by, bz, 9.8f, s * 2.2f, 9.8f, hi,
                hx, hy, hz, 11.9f, s * 0.7f, 12.7f, ear, stride = 2)
            band(hx, hy, hz, 11.9f, s * 0.7f, 12.7f, ear,
                mx, my, mz, 13.1f, 0f, 13.8f, ear, stride = 2)
            band(mx, my, mz, 13.1f, 0f, 13.8f, ear, lx, ly, lz, 13f, -s * 0.8f, 11.9f, ear, stride = 2)
            band(lx, ly, lz, 13f, -s * 0.8f, 11.9f, ear, x, ey, z, 10.6f, -s * 1.3f, 8.5f, ear, stride = 2)
            band(x, ey, z, 10.6f, -s * 1.3f, 8.5f, ear,
                x - s * 1.6f, ey + 4.6f, z, 6.8f, -s * 0.8f, 5.7f, ear, stride = 2)
            band(x - s * 1.6f, ey + 4.6f, z, 6.8f, -s * 0.8f, 5.7f, ear,
                x - s * 3f, ey + 6.7f, z, 0f, 0f, 0f, hi, stride = 2)
            for (k in -1..1) {
                val u = s * k * 5f
                val xx = x + u
                val yy = ey + 6f + k * 1.4f - abs(k) * 4.6f
                val color = mix(ear, hi, 0.6f - k * 0.3f)
                lock(bx + u, by + 1f, bz + 9.6f, mx + u, my + 4f, mz + 12.3f,
                    3.54f, s * 2.2f, hi, color)
                lock(mx + u, my - 4f + k * 2f, mz + 12f, xx - s * 2f, yy, z + 3f,
                    3.32f, s * 1.2f, ear, hi)
            }
            anchors.place(this, if (s < 0) "earL" else "earR", x, ey, z)
            part = 0
        }
    }

    /** 五官落在鼻梁曲面上，侧转时允许较远的眉眼被面部遮挡。 */
    fun brows(c: Canvas, ch: PixelCharacter, model: FigurineDynamics, p: StackPose, y: Float) {
        val pal = ch.paletteArgb
        for (s in -1..1 step 2) with(c) {
            val lift = p.excitement * 2f - p.balanceX * s * 1.8f - p.focus
            val by = y - 10f - lift
            val cream = pal[9]
            when (model) {
                LION -> {
                    line(s * 10f, by + 1f, 31f, s * 15f, by - 2f, 30f, 1.2f, 2f, pal[7], flat = true)
                    line(s * 15f, by - 2f, 30f, s * 21f, by, 27f, 2f, 0.6f, pal[7], flat = true)
                }
                TIGER -> {
                    line(s * 13f, by + 2f, 31f, s * 23f, by - 3f, 25f, 2.8f, 1f, cream, flat = true)
                    line(s * 16f, by - 4f, 29f, s * 25f, by - 7f, 22f, 2f, 0.55f, pal[8], flat = true)
                }
                DOG -> {
                    val x = s * 17f
                    val z = model.browDepth(x, by - y - 1f)
                    furLock(x - 3.7f * s, by - 0.3f, z + 1f, x + s * 4.1f, by - 1.7f, z - 1.2f,
                        s * 0.32f, 0f, 1f, 2.2f, pal[2], cream, s)
                }
                FOX -> line(s * 12f, by + 3f, 31f, s * 20f, by - 2f, 26f, 1.5f, 0.5f, pal[4], flat = true)
                else -> line(s * 13f, by, 31f, s * 18f, by + 1f, 29f, 1.5f, 0.7f, pal[2], flat = true)
            }
        }
    }

    fun snoutDepth(model: FigurineDynamics) = when (model) {
        PANDA -> 43f
        CAPYBARA -> 53f
        DOG -> 41f
        BUNNY -> 37.5f
        LION -> 37f
        TIGER -> 36f
        FOX -> 39.5f
        else -> 36f
    }

    fun muzzle(c: Canvas, ch: PixelCharacter, model: FigurineDynamics, p: StackPose, x: Float, y: Float, z: Float) {
        val dog = model == DOG
        val cat = model == CAT
        val fox = model == FOX
        val lion = model == LION
        val nose = ch.paletteArgb[10]
        val ink = if (cat) ch.paletteArgb[8] else OUTLINE_ARGB
        val w = when { model == PANDA -> 5.3f; cat -> 2.7f; fox -> 3.1f; lion -> 4.4f; dog -> 4.9f; else -> 3.8f }
        val smile = when { cat -> 4.5f; fox -> 6f; dog -> 7f; else -> 6.5f }
        val ny = y - if (cat || fox) 5f else 6f
        with(c) {
            val cream = if (model == BUNNY) WHITE_ARGB else ch.paletteArgb[9]
            for (side in -1..1 step 2) {
                val r = if (dog || lion || model == TIGER) 6.4f else 4.84f
                solidOval(x + side * r * 0.72f, ny + 2.1f, z - 2.13f,
                    r, r * 0.7f, 2.59f, mix(cream, WHITE_ARGB, 0.32f))
            }
            polished {
                solidOval(x, ny - 0.19f, z + 0.5f, w * 1.09f, w * 0.55f, w * 0.51f, nose)
                for (side in -1..1 step 2) {
                    solidOval(x + side * w * 0.54f, ny + 0.48f, z + w * 0.42f + 0.68f, w * 0.2f, w * 0.13f,
                        0.31f, mix(nose, PUPIL_DARK_ARGB, 0.6f), flat = true)
                }
            }
            tri(x - w, ny, z + 1f, nose, x + w, ny, z + 1f, nose, x, ny + w * 0.88f, z + 1f, nose, flat = true)
            sph(x - w * 0.34f, ny - 0.78f, z + w * 0.5f + 0.56f, 0.72f, mix(nose, WHITE_ARGB, 0.65f), flat = true)
            if (p.surprisedMouth || p.mood == "roar") {
                ellip(x, y + 1f, z, if (lion) 7f else 4.2f, 5f, 2f, SculptCanvas.DARK_MOUTH_ARGB, flat = true)
                if (lion) for (s in -1..1 step 2) {
                    tri(x + s * 3f, y - 3f, z + 2f, WHITE_ARGB, x + s * 6f, y - 2f, z + 2f, WHITE_ARGB,
                        x + s * 4f, y + 1f, z + 2f, CREAM_ARGB, flat = true)
                }
            } else if (dog && p.rest < 0.5f) {
                solidOval(x, y + 0.5f, z, 6f, 3.6f, 1.8f, ink, flat = true)
                val tongue = 3.6f + p.excitement * 1.6f + 0.7f * sin(p.animSec * 8f)
                solidOval(x, y + tongue * 0.68f, z + 1.6f, 3.8f, tongue, 1f, SculptCanvas.TONGUE_ARGB)
                line(x, y, z + 2.7f, x, y + 2f, z + 2.7f, 0.6f, 0.4f, SculptCanvas.DARK_MOUTH_ARGB, flat = true)
            } else if (fox) {
                line(x - 4f, y - 1f, z, x + 1f, y, z, 0.8f, 1.1f, ink, flat = true)
                line(x + 1f, y, z, x + smile, y - 3f, z - 1f, 1.1f, 0.65f, ink, flat = true)
            } else {
                val dip = if (lion) 1.7f else 0.6f
                line(x, ny + 1f, z, x, y - 1.5f, z, 0.85f, 0.8f, ink, flat = true)
                for (s in -1..1 step 2) {
                    line(x, y - 1.5f, z, x + s * smile * 0.48f, y + dip, z, 1.1f, 1.1f, ink, flat = true)
                    line(x + s * smile * 0.48f, y + dip, z, x + s * smile, y - 1f, z - 0.4f, 1.1f, 0.9f, ink, flat = true)
                }
            }
            for (s in -1..1 step 2) {
                val speck = mix(ch.paletteArgb[9], ink, 0.54f)
                for (i in 0..2) sph(x + s * (w + 2.6f + i * 2f), ny + (i % 2) * 2.1f,
                    z - i * 0.8f, 0.65f, speck, flat = true, outlineTag = false)
            }
            if (fox || cat || model == TIGER || model == BUNNY) {
                val whisker = mix(OUTLINE_ARGB, ch.paletteArgb[1], 0.38f)
                for (s in -1..1 step 2) {
                    val flick = sin(p.animSec * 3.1f + s) * 0.87f - p.depth * 2f
                    for (i in 0..2) {
                        val y1 = ny - 3.3f + i * 4f + flick
                        val x0 = s * (10f + i * 0.85f)
                        val z0 = model.browDepth(x0, ny + i - y + 16f) + 0.9f
                        line(x0, ny + i * 1.5f, z0, s * 30f, y1, 30f,
                            0.65f, 0.46f, whisker, flat = true)
                        line(s * 30f, y1, 30f, s * (46f - 3.3f * i), y1 + i * 1.8f, 24f,
                            0.46f, 0.15f, whisker, flat = true)
                    }
                }
            }
        }
    }
}
