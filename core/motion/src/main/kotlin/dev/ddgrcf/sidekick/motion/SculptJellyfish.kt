package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** 伞缘、口腕和触手共用一次喷射的相位，末梢依次跟进。 */
internal class SculptJellyfish(private val c: Canvas, ch: PixelCharacter, private val pose: StackPose) {
    private companion object {
        const val SIDES = 24
        const val SAMPLES = 16
        val radial = FloatArray(SIDES) { cos(it * PI / 12).toFloat() }
        val lateral = FloatArray(SIDES) { sin(it * PI / 12).toFloat() }
        val radii = floatArrayOf(0f, 0.21f, 0.40f, 0.55f, 0.67f, 0.78f, 0.86f, 0.93f, 0.97f, 1f, 0.98f, 0.93f)
        val heights = floatArrayOf(-54f, -53.3f, -51f, -47.6f, -43f, -38f, -32f, -25.5f, -19f, -9f, -3f, 2f)
        val veinWidth = FloatArray(radii.size) { 0.39f * sin((it - 4) * PI.toFloat() / 7f) }
        val along = FloatArray(SAMPLES) { it.toFloat() / (SAMPLES - 1) }
        val oralWidth = FloatArray(SAMPLES) {
            val u = along[it]
            (7.5f - 5.1f * u) * (0.9f + 0.4f * sin(u * 16f))
        }
        val strandWidth = FloatArray(SAMPLES) { 2.7f - 1.7f * along[it] }
    }

    private val blue = ch.paletteArgb[1]
    private val sky = ch.paletteArgb[2]
    private val violet = ch.paletteArgb[8]
    private val pink = ch.paletteArgb[7]
    private val glow = ch.eyeArgb
    private val fringe = mix(violet, glow, 0.27f)
    private val colors = intArrayOf(sky, mix(sky, glow, 0.5f), glow, mix(glow, sky, 0.5f), sky,
        mix(sky, blue, 0.5f), blue, blue, blue, violet, pink, sky)
    private val form = ch.form
    private val t = pose.animSec
    private val scene = pose.scene
    private val swim = if (scene?.action == SceneAction.SWIM) scene.intensity else 0f
    private val dive = if (scene?.action == SceneAction.DIVE) scene.intensity else 0f
    private val current = (scene?.seconds ?: 0f) * 1.52f
    private val phase = t * 4.25f + (swim + dive) * 0.36f * sin(current)
    private val steering = (scene?.turnBank ?: 0f) * (1f - pose.rest)
    private val lag = (scene?.turnLag ?: 0f) * (1f - pose.rest)
    private val drift = swim * sin(current)
    private val plunge = dive * (0.75f + 0.25f * sin(current))
    private val reach = maxOf(pose.depth, pose.reach)
    private val recoil = maxOf(-pose.depth, pose.compress)
    private val effort = pose.motionScale * (pose.resting(1f, 0.21f) + 0.3f * pose.excitement - 0.2f * pose.focus) +
        (0.55f * swim + 0.26f * dive) * (1f - pose.rest)
    private val squeeze = (pulse(phase) - 0.5f) * effort + 0.43f * (reach + recoil) + 0.48f * plunge
    private val radius = 44f + 10f * form.strength - 9f * squeeze
    private val rise = -8f - 12f * (pulse(phase - 0.86f) - 0.5f) * effort - 7f * pose.airborne + 5f * recoil + 11f * plunge
    private val lean = pose.balanceX * 0.15f + pose.neck * 0.5f + 0.22f * drift + 0.12f * steering
    private val depth = pose.depth * 16f + 9f * swim * cos(current) - 16f * plunge

    class Scratch {
        val prevRing = Array(SIDES) { Vec3() }
        val nextRing = Array(SIDES) { Vec3() }
        val rim = Array(SIDES) { Vec3() }
        val xs = FloatArray(SAMPLES)
        val ys = FloatArray(SAMPLES)
        val zs = FloatArray(SAMPLES)
        val phase = FloatArray(SAMPLES)
        val delay = FloatArray(SAMPLES)
        val trail = FloatArray(SAMPLES)
        val spread = FloatArray(SAMPLES)
        val curl = FloatArray(SAMPLES)
        val bendX = FloatArray(SAMPLES)
        val bendZ = FloatArray(SAMPLES)
        val shimmer = FloatArray(radii.size)
        val frontFaces = BooleanArray(radii.size * SIDES)
    }

    private val prevRing = c.jellyfish.prevRing
    private val nextRing = c.jellyfish.nextRing
    private val rim = c.jellyfish.rim
    private val xs = c.jellyfish.xs
    private val ys = c.jellyfish.ys
    private val zs = c.jellyfish.zs

    // 弯曲相位使收缩快、回弹慢；周期首尾的位置和速度连续。
    private fun pulse(a: Float) = 0.5f - 0.5f * cos(a + 0.68f * (1f - cos(a)))

    private fun surface(p: Vec3, i: Int, j: Int) {
        val r = radii[i] * radius
        val drop = if (i == radii.lastIndex && j % 2 == 0) 3.5f else 0f
        val y = heights[i] * (1f + squeeze * 0.21f) + drop
        p.set(r * radial[j] - y * lean, rise + y + r * radial[j] * lean, depth + r * lateral[j])
    }

    fun draw() {
        for (i in 1..radii.lastIndex) c.jellyfish.shimmer[i] = 0.08f * sin(t * 2f - i * 0.6f)
        for (j in rim.indices) surface(rim[j], radii.lastIndex, j)
        shell(front = false)
        prepareTendrils()
        for (j in rim.indices step 2) tendril(j, oral = false)
        for (j in 0 until SIDES step 6) tendril(j, oral = true)
        star()
        shell(front = true)
        if (form.crest > 0f) for (j in 0 until SIDES step 4) {
            val root = rim[j]
            val size = form.crest * (10f + 8f * form.study)
            c.featherBlade(root.x, root.y, root.z,
                root.x + radial[j] * size, root.y - size, root.z + lateral[j] * size,
                size * 0.31f, violet, glow, alpha = 0.76f)
        }
        for (k in 0..5) {
            val a = pose.orbitSec * 0.79f + k * PI.toFloat() / 3f
            val x = cos(a) * (radius + 14f + form.reach * 5f) + lean * 17f
            val y = rise - 13f + sin(a * 2f) * 11f - x * lean
            val z = sin(a) * (radius + 12f) + depth
            val near = ((x * c.m20 + (z - depth) * c.m22) / radius + 1f).coerceIn(0f, 1f)
            c.glowSph(x, y, z, 7f, glow, 0.75f * near)
            c.sph(x, y, z, 2.1f * near, WHITE_ARGB, flat = true, outlineTag = false)
        }
    }

    // 先画远侧伞膜，让星核和后方触手透过近侧膜。相邻两圈的顶点和光脉共享。
    private fun shell(front: Boolean) {
        var prev = prevRing
        var next = nextRing
        for (i in radii.indices) {
            for (j in next.indices) surface(next[j], i, j)
            if (i > 0) for (j in next.indices) {
                val k = (j + 1) % SIDES
                val a = prev[j]
                val b = prev[k]
                val d = next[k]
                val e = next[j]
                // 两遍绘制共用本帧的视角和几何，远侧遍历时同时记录近侧面。
                val index = i * SIDES + j
                if (!front) {
                    val ax = c.pxOf(a.x, a.y, a.z)
                    val ay = c.pyOf(a.x, a.y, a.z)
                    val area = (c.pxOf(d.x, d.y, d.z) - ax) * (c.pyOf(e.x, e.y, e.z) - ay) -
                        (c.pyOf(d.x, d.y, d.z) - ay) * (c.pxOf(e.x, e.y, e.z) - ax)
                    c.jellyfish.frontFaces[index] = area < 0f
                }
                if (c.jellyfish.frontFaces[index] != front) continue
                val fold = if (j % 2 == 0) 0.24f else 0.04f
                val shade = fold + c.jellyfish.shimmer[i]
                val alpha = when {
                    i == radii.lastIndex -> 0.94f
                    !front -> 0.46f
                    i in 5..9 -> 0.29f
                    else -> 0.70f
                }
                c.quad(a.x, a.y, a.z, mix(colors[i - 1], WHITE_ARGB, shade),
                    b.x, b.y, b.z, colors[i - 1], d.x, d.y, d.z, colors[i],
                    e.x, e.y, e.z, mix(colors[i], WHITE_ARGB, shade), flat = true, alpha = alpha)
                if (front && j % 2 == 0 && i >= 3) {
                    val light = mix(colors[i], WHITE_ARGB, 0.46f)
                    // 放射管分成两股包住胶质伞瓣，末端在伞缘重新汇合。
                    if (i >= 5 && j % 6 != 0) {
                        val width = veinWidth[i]
                        val before = veinWidth[i - 1]
                        for (side in -1..1 step 2) {
                            val n = (j + side + SIDES) % SIDES
                            val v = prev[n]
                            val w = next[n]
                            c.line(a.x + before * (v.x - a.x), a.y + before * (v.y - a.y), a.z + before * (v.z - a.z),
                                e.x + width * (w.x - e.x), e.y + width * (w.y - e.y), e.z + width * (w.z - e.z),
                                0.49f, 0.42f, mix(colors[i - 1], violet, 0.48f), light, flat = true)
                        }
                    }
                    if (i < 5 || i > 8 || j % 6 != 0) {
                        c.line(a.x, a.y, a.z, e.x, e.y, e.z, 0.36f, 0.39f, light, flat = true)
                    }
                    if (i == 4 || i == 9) c.sph(e.x, e.y, e.z, 1.25f, WHITE_ARGB, flat = true)
                }
                if (i == radii.lastIndex && front) {
                    val x = (e.x + d.x) * 0.5f
                    val y = (e.y + d.y) * 0.5f + 1.1f
                    val z = (e.z + d.z) * 0.5f
                    val r = if (j % 2 == 0) 2.16f else 1.63f
                    c.solidOval(x, y + r * 0.41f, z, 1.62f, r, 1.62f, glow)
                    c.sph(x, y - 0.28f, z, 0.96f, WHITE_ARGB, flat = true)
                    c.line(e.x, e.y, e.z, x, y, z, 0.75f, 1f, fringe, flat = true)
                    c.line(x, y, z, d.x, d.y, d.z, 1f, 0.75f, fringe, flat = true)
                }
                if (front && j % 2 == 0 && i in 4..10 && (i % 2 == 0 || i == 9)) {
                    c.glowSph(e.x, e.y, e.z, if (i == 4) 6f else 3f, WHITE_ARGB, 0.64f)
                }
            }
            val swap = prev
            prev = next
            next = swap
        }
    }

    /** 每帧按离伞缘的距离计算一次延迟与水流。各触须的波形、提拉仍单独计算。 */
    private fun prepareTendrils() {
        val flow = c.jellyfish
        for (i in along.indices) {
            val u = along[i]
            val a = phase - u * 4.1f
            val delayed = (pulse(a) - 0.5f) * effort
            flow.phase[i] = a
            flow.delay[i] = delayed
            flow.trail[i] = u * u * (pose.earLag + steering * 0.68f + u * lag * 0.54f)
            flow.spread[i] = radius * (0.93f - u * (0.20f + 0.37f * delayed + 0.26f * reach - 0.12f * recoil))
            val bend = current - u * 1.8f
            flow.curl[i] = plunge * u * u
            flow.bendX[i] = 15f * u * swim * sin(bend)
            flow.bendZ[i] = 9f * u * swim * cos(bend)
        }
    }

    private fun tendril(j: Int, oral: Boolean) {
        val root = rim[j]
        val long = j % 6 == 0
        val side = radial[j]
        val lift = if (side < 0f) pose.pawL else pose.pawR
        val length = when {
            oral -> 55f
            long -> 84f
            j % 4 == 0 -> 73f
            else -> 63f
        } - 11f * pose.rest + (if (long) 3f else 12f) * form.softness
        val reachX = if (oral) 0f else side * lift * 3.2f
        val flow = c.jellyfish
        for (i in xs.indices) {
            val u = along[i]
            val a = flow.phase[i]
            val delayed = flow.delay[i]
            val trail = flow.trail[i]
            val spread = if (oral) 10f else flow.spread[i]
            val wave = sin(a + j * 0.54f) * (if (oral) 9f else 14f) * effort
            val vertical = cos(a + j)
            // 伞先受力，口腕和触须沿长度依次转向，末梢在下潜时向外回卷。
            val curl = flow.curl[i]
            xs[i] = side * spread + u * (wave + reachX + 8f * pose.stride) - 19f * trail +
                (root.x - side * radius * 0.93f) * (1f - u) - flow.bendX[i] + side * curl * 16f
            ys[i] = root.y - 3f + u * (length + delayed * 9f - lift * 4.8f) + 4f * u * vertical - 27f * curl
            zs[i] = depth * (1f - u) + lateral[j] * spread + u * (vertical * 8f + 16f * reach) +
                lateral[j] * curl * 16f - flow.bendZ[i]
        }
        val color = if (oral) pink else if (j % 4 == 0) violet else blue
        strand(oral, color, if (long) violet else pink)
        if (!oral && long) {
            val last = xs.lastIndex
            c.glowSph(xs[last], ys[last], zs[last], 7f, glow, 0.74f)
            c.sph(xs[last], ys[last], zs[last], 2f, glow, flat = true, outlineTag = false)
            if (abs(side) > 0.9f) c.anchors.place(c, if (side < 0f) "pawL" else "pawR", xs[last], ys[last], zs[last])
        }
    }

    /** 圆形触须的两条轮廓线同时垂直于切线和视线，侧身时仍保留直径。 */
    private fun strand(oral: Boolean, root: Int, tip: Int) {
        var lastX = 0f
        var lastY = 0f
        var lastZ = 0f
        var lastColor = root
        for (i in xs.indices) {
            val u = along[i]
            val a = maxOf(0, i - 1)
            val b = minOf(xs.lastIndex, i + 1)
            val dx = xs[b] - xs[a]
            val dy = ys[b] - ys[a]
            val dz = zs[b] - zs[a]
            val nx = c.m21 * dz - c.m22 * dy
            val ny = c.m22 * dx - c.m20 * dz
            val nz = c.m20 * dy - c.m21 * dx
            val width = if (oral) oralWidth[i] else strandWidth[i]
            val scale = width / sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(0.01f)
            val x = nx * scale
            val y = ny * scale
            val z = nz * scale
            val color = mix(root, tip, u)
            if (i > 0) {
                val ridge = mix(color, if (oral) sky else glow, 0.74f)
                val shine = mix(lastColor, WHITE_ARGB, 0.67f)
                val ax = xs[a] + c.m20 * width * 0.43f
                val ay = ys[a] + c.m21 * width * 0.43f
                val az = zs[a] + c.m22 * width * 0.43f
                val bx = xs[i] + c.m20 * width * 0.43f
                val by = ys[i] + c.m21 * width * 0.43f
                val bz = zs[i] + c.m22 * width * 0.43f
                c.quad(xs[a] + lastX, ys[a] + lastY, zs[a] + lastZ, lastColor,
                    ax, ay, az, shine, bx, by, bz, ridge,
                    xs[i] + x, ys[i] + y, zs[i] + z, color, alpha = 0.77f, outlineTag = false)
                c.quad(ax, ay, az, shine,
                    xs[a] - lastX, ys[a] - lastY, zs[a] - lastZ, lastColor,
                    xs[i] - x, ys[i] - y, zs[i] - z, color,
                    bx, by, bz, ridge, alpha = 0.85f, outlineTag = false)
                if (oral) {
                    val frill = if (i % 2 == 0) 1.48f else -1.48f
                    c.tri(ax, ay, az, violet, bx, by, bz, ridge,
                        xs[i] + x * frill, ys[i] + y * frill, zs[i] + z * frill, pink, alpha = 0.7f)
                }
            }
            lastX = x
            lastY = y
            lastZ = z
            lastColor = color
        }
    }

    private fun star() {
        val x = 24f * lean + pose.gazeX * 3f
        val y = rise - 22f - 3f * pose.gazeZ
        val z = depth + 10f
        c.anchors.face(c, x, y, z, 8f)
        c.anchors.place(c, "body", lean * 22f, rise - 22f, depth)
        // 水母没有眼睑，休息时由星核收拢、光晕变暗传达睡意。
        c.glowSph(x, y, z, radius * 0.74f, pink, pose.resting(0.73f, 0.24f))
        val r = 17f + 2f * squeeze - 5f * pose.rest
        for (k in 0..5) {
            val a = k * PI.toFloat() / 3f + t * 0.36f
            val ex = x + cos(a) * r
            val ey = y + sin(a) * r
            val ez = z + 2f * sin(a)
            // 六角星不是平片，两侧有一对突起的晶锥。侧视依然可见斜切面和发光脊。
            for (side in -1..1 step 2) {
                val angle = a + side * PI.toFloat() / 6f
                val dx = x + cos(angle) * r * 0.53f
                val dy = y + sin(angle) * r * 0.53f
                val edge = if (side < 0) violet else glow
                c.tri(x, y, z - r * 0.77f, glow, ex, ey, ez, WHITE_ARGB, dx, dy, z, edge)
                c.tri(x, y, z + r * 0.77f, WHITE_ARGB, ex, ey, ez, pink, dx, dy, z, edge)
                c.line(ex, ey, ez, dx, dy, z, 0.39f, 0.71f, WHITE_ARGB, sky, flat = true)
            }
        }
        c.solidOval(x, y, z, 4.6f, 4.6f, r * 0.88f, WHITE_ARGB, flat = true)
    }
}
