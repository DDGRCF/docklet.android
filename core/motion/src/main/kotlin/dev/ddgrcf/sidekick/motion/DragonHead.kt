package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Basis3
import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.DARK_MOUTH_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.TONGUE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** 眼眶、颌骨、鬃毛、龙须共享颈部末端给出的朝向，朝前、侧倾和俯冲使用同一头骨。 */
internal object DragonHead {
    /** 以颧弓、眼窝、鼻梁和吻垫的连续横截面构造头骨。下颌从颊后铰接，张口时牙床跟随。 */
    private fun Canvas.dragonSkull(b: Basis3, ch: PixelCharacter, drop: Float) {
        val scale = ch.paletteArgb[1]
        val light = ch.paletteArgb[2]
        val ivory = ch.paletteArgb[9]
        val lip = mix(ivory, scale, 0.22f)
        // 身体已绘制完毕。复用同一画布上的龙身截面。
        var prev = dragon.ringA
        var curr = dragon.ringB
        var first = true
        var last = scale
        fun section(x: Float, y: Float, h: Float, w: Float, tint: Int, squareness: Float = 0f) {
            for (j in curr.indices) {
                val ny = DragonSpine.radial[j]
                val nz = DragonSpine.lateral[j]
                val ly = y + ny * h * (1f + nz * nz * squareness)
                val lz = nz * w * (1f + ny * ny * squareness)
                curr[j].set(b.wx(x, ly, lz), b.wy(x, ly, lz), b.wz(x, ly, lz))
            }
            if (!first) for (j in curr.indices) {
                val k = (j + 1) % curr.size
                val a = prev[j]
                val e = prev[k]
                val d = curr[k]
                val f = curr[j]
                quad(a.x, a.y, a.z, last, e.x, e.y, e.z, last, d.x, d.y, d.z, tint, f.x, f.y, f.z, tint)
            }
            val swap = prev
            prev = curr
            curr = swap
            last = tint
            first = false
        }
        section(-19f, 0f, 0f, 0f, scale)
        section(-14f, 0f, 11f, 12f, scale)
        section(-7f, 0f, 15.9f, 18.1f, scale)
        section(0f, 0.64f, 16.8f, 18.6f, light, 0.14f)
        section(7f, -1f, 13.7f, 15.7f, scale)
        section(12f, -1.85f, 10.6f, 13.1f, scale)
        section(17f, -1.6f, 8f, 10.8f, light, 0.14f)
        section(25f, -1.5f, 6.9f, 10.1f, scale, 0.29f)
        section(31f, -1.2f, 7f, 10.5f, light, 0.39f)
        section(36f, -1f, 5.4f, 8.7f, light, 0.36f)
        section(38f, 0f, 2.8f, 6.2f, light)
        section(38.8f, 0f, 0f, 0f, light)
        first = true
        section(-6f, 5f, 0f, 0f, lip)
        section(3f, 6.53f, 7f, 13.2f, lip)
        section(10f, 7f + drop * 0.31f, 5.8f, 11f, ivory)
        section(18f, 7f + drop * 0.7f, 4.7f, 9.6f, ivory, 0.31f)
        section(28f, 7f + drop, 4.59f, 8.7f, ivory, 0.31f)
        section(32f, 7f + drop, 3.93f, 7.2f, lip, 0.31f)
        section(34.8f, 6.8f + drop, 0f, 0f, ivory)
    }

    fun draw(
        c: Canvas, ch: PixelCharacter, b: Basis3,
        path: DragonFlight, roar: Boolean, pose: StackPose,
    ) {
        val t = pose.animSec
        val pal = ch.paletteArgb
        val body = pal[1]
        val hi = pal[2]
        val fin = pal[7]
        val horn = pal[5]
        val form = ch.form
        val mane = pal[4]
        val eye = ch.eyeArgb

        // 两侧鬃毛顺着颧弓展开，短颊鳍覆盖根部，最长一束在耳下拖曳。
        val fire = path == DragonFlight.EMBER
        val ice = path == DragonFlight.FROST
        val storm = path == DragonFlight.STORM
        // 霜龙的晶角贴着头骨向后收，盘旋侧倾时角尖仍在画幅内。
        val antler = if (ice) with(b) {
            Basis3(ox, oy, oz, fx, fy, fz, dx, dy, dz, rx, ry, rz, sc = 0.86f)
        } else b
        for (sd in -1..1 step 2) {
            for (i in 0..4) {
                val sway = sin(t * 4.1f - i * 0.6f + sd) * pose.motionScale * 3f
                val root = -10f + i * 5.6f
                val x = -23f - (if (i % 2 == 1) 9f else 0f) - 16f * form.softness
                val y = root * (1.68f + form.softness * 0.8f) + sway - if (fire) 5f else 0f
                val z = (33f - abs(i - 1) * 3.6f + form.softness * 7f + pose.earLag * sd * 4f) * sd
                val k = if (ice) 0.61f else 1f
                val shade = if (i % 2 == 0) mane else body
                val light = if (i % 2 == 0) hi else fin
                c.localLine(b, -4f, root, 10f * sd, x * 0.5f, (root + y) * 0.45f, z * 0.68f,
                    6.8f, 4.7f * k, shade, light)
                c.localLine(b, x * 0.5f, (root + y) * 0.45f, z * 0.68f,
                    x, y, z, 4.7f * k, 0.38f, light, mix(light, WHITE_ARGB, 0.63f))
                val mid = 16f * sd
                val tx = x * 0.75f
                val ty = y + if (i < 2) -3.8f else 3.8f
                c.furLock(b.wx(-2f, root, mid), b.wy(-2f, root, mid), b.wz(-2f, root, mid),
                    b.wx(tx, ty, z), b.wy(tx, ty, z), b.wz(tx, ty, z),
                    b.rx * sd, b.ry * sd, b.rz * sd, 4f * k, fin, mix(hi, WHITE_ARGB, 0.41f), i)
            }
            val zs = sd * 9.0f
            val x = -45f - 9f * form.reach
            val y = -44f - 12f * form.reach
            val z = zs + sd * (14f + form.reach * 3f)
            c.polished {
                val amber = mix(horn, pal[8], 0.48f)
                localLine(antler, -3f, -11f, zs, -18f, -21f, zs + sd * 5f, 5.0f, 3.4f, amber, horn)
                localLine(antler, -18f, -21f, zs + sd * 5f, -34f, -35f, zs + sd * 9f, 3.4f, 2.4f, horn)
                localLine(antler, -34f, -35f, zs + sd * 9f, x, y, z, 2.4f + form.strength, 0.55f, horn, WHITE_ARGB)
                // 角根的骨环沿主枝收细。雷龙分枝折向外，赤龙回弯，霜龙晶簇成对生长。
                for (i in 0..2) {
                    val u = i * 0.25f
                    localLine(antler, -8f - 15f * u, -14f - 10f * u, zs + sd * (1.6f + 5f * u),
                        -10f - 15f * u, -15.4f - 10f * u, zs + sd * (2.3f + 5f * u),
                        4.95f - 1.68f * u, 4.65f - 1.68f * u, amber, mix(horn, WHITE_ARGB, 0.47f))
                }
                val fork = if (storm) 20f else if (ice) 14f else 9f
                localLine(antler, -18f, -21f, zs + sd * 5f, -16f, -29f, zs + sd * fork,
                    if (ice) 3.6f else 2.6f, 1.72f, horn, fin)
                localLine(antler, -16f, -29f, zs + sd * fork, if (fire) -23f else -12f,
                    if (storm) -40f else -36f, zs + sd * (fork - 1.6f), 1.72f, 0.29f, fin, WHITE_ARGB)
                if (!fire) localLine(antler, -34f, -35f, zs + sd * 9f, -27f, -48f,
                    zs + sd * 11f, 2.15f, 0.42f, horn, WHITE_ARGB)
            }
            if (form.crest > 0f) {
                val branch = form.crest * (0.7f + form.study * 0.7f)
                c.localLine(antler, -34f, -35f, zs + sd * 9f, -34f - 19f * branch, -35f - 4f * branch,
                    zs + sd * (9f + 10f * branch), 2.6f * branch, 0.52f * branch, horn, eye)
                c.localSph(antler, x, y, z, form.crest * (1.4f + 2.4f * form.study), eye)
                for (i in 0..2) {
                    val span = form.crest * (0.76f + form.bond * 0.62f)
                    val ay = 3f + 4f * i
                    val az = sd * 15f
                    val ex = -10f - (35f - i * 3f) * span
                    val ey = ay + (i * 12f - 7f + sin(t * 3.6f - i) * 5f) * span
                    val ez = az + sd * span * 12f
                    c.featherBlade(b.wx(-8f, ay, az), b.wy(-8f, ay, az), b.wz(-8f, ay, az),
                        b.wx(ex, ey, ez), b.wy(ex, ey, ez), b.wz(ex, ey, ez),
                        7f * span, fin, mix(hi, WHITE_ARGB, 0.6f))
                }
            }
            c.localLine(b, -8f, -6f, zs + sd * 2.2f, -23f, -10f, zs + sd * 7.2f, 4.2f, 1.1f, body, hi)
        }

        val jawDrop = if (roar) 11.5f else 4.2f
        c.dragonSkull(b, ch, jawDrop)
        c.polished {
            localLine(b, -8f, -15f, 0f, 13f, -11.8f, 0f, 3.7f, 1.2f, horn, hi)
            localLine(b, -6f, -15f, 0f, -15f, -25f, 0f, 4.3f, 0.3f, hi, fin)
            localSph(b, 6.2f, -14.6f, 0f, 3.8f, mix(horn, body, 0.31f))
            // 额晶嵌入角质底座，沿眉骨斜面朝前上方，俯冲、侧倾时随头骨转动。
            val brow = Basis3(b.wx(8.8f, -16.55f, 0f), b.wy(8.8f, -16.55f, 0f), b.wz(8.8f, -16.55f, 0f),
                -b.rx, -b.ry, -b.rz,
                0.6f * b.fx + 0.8f * b.dx, 0.6f * b.fy + 0.8f * b.dy, 0.6f * b.fz + 0.8f * b.dz,
                0.8f * b.fx - 0.6f * b.dx, 0.8f * b.fy - 0.6f * b.dy, 0.8f * b.fz - 0.6f * b.dz, b.sc)
            val w = if (storm) 3.8f else if (ice) 3.32f else 2.94f
            val h = if (ice) 2.76f else if (fire) 3.24f else 3.86f
            facet(detail, 0f, 0f, 0f, w, h, 1.93f, eye, mix(eye, WHITE_ARGB, 0.88f), brow)
        }
        for (sd in -1..1 step 2) {
            for (i in 0..2) {
                val y = 1f + 3.7f * i
                c.localLine(b, -2f, y, sd * 18f, -14f + i * 1.8f, y - 4f, sd * 16f,
                    1.1f, 0.25f, mix(hi, horn, 0.55f), body)
            }
        }

        // 鼻梁和鼻翼之间保留沟槽。
        c.localLine(b, 18f, -8f, 0f, 35f, -6.2f, 0f, 1.5f, 2.6f, hi, fin)
        for (sd in -1..1 step 2) {
            val rim = mix(hi, body, 0.52f)
            c.solidOval(35.9f, -2.2f, sd * 5f, 3.1f, 3.6f, 4.4f, rim, b)
            c.solidOval(38.3f, -2.9f, sd * 5f, 0.91f, 1.75f, 2.1f, OUTLINE_ARGB, b, flat = true)
            c.localLine(b, 38.3f, -4.7f, sd * 4.1f, 37.4f, -4.18f, sd * 7f,
                0.78f, 0.45f, mix(hi, WHITE_ARGB, 0.5f))
        }

        c.solidOval(21f, 6.2f + jawDrop * 0.35f, 0f, 12f, 2.7f + 0.19f * jawDrop,
            8.6f, DARK_MOUTH_ARGB, b, flat = true)
        if (roar) c.solidOval(22f, 12.3f, 0f, 8.2f, 2f, 5.4f, TONGUE_ARGB, b)
        c.localLine(b, 26f, 8f + jawDrop, 0f, 17f, 17.5f + jawDrop, 0f, 3.0f, 1.0f, mane)
        for (sd in -1..1 step 2) {
            val zt = sd * 8.2f
            c.localLine(b, 25f, 4.2f, zt, 26f, 10.6f + if (roar) 1.5f else 0f, zt, 1.8f, 0.55f, WHITE_ARGB)
            c.localLine(b, 17f, 4.5f, zt, 17.5f, 9.2f, zt, 1.4f, 0.45f, WHITE_ARGB)
            if (roar) c.localLine(b, 22f, 15.5f, zt * 0.85f, 23f, 9.8f, zt * 0.85f, 1.6f, 0.55f, WHITE_ARGB)
        }

        // 眼座的局部法线同时朝前和向外，眼球不再随镜头侧转突然缩小。
        for (sd in -1..1 step 2) {
            val ze = sd * 13.6f
            val socket = b.socket(9.7f, -7.35f, ze, 0.86f)
            if (pose.blink || pose.rest > 0.65f) {
                c.localLine(socket, -6f, -0.91f, 1.2f, 0f, 1.8f, 1.4f, 0.7f, 1.35f, OUTLINE_ARGB)
                c.localLine(socket, 0f, 1.8f, 1.4f, 6f, -0.91f, 1.2f, 1.35f, 0.7f, OUTLINE_ARGB)
            } else {
                val gx = pose.gazeX + 0.62f * sd
                c.creatureEye(socket, 7.2f, 6.55f - 0.75f * pose.focus, eye, gx, -pose.gazeZ, 0.49f)
            }
            val ridge = if (pose.angryEyes) -8.5f else -12.4f
            c.localLine(b, 15f, ridge, ze, 2f, -15.6f, ze + sd * 1.6f, 2f, 3.2f, fin, horn)
            c.localLine(b, 2f, -15.6f, ze + sd * 1.6f, -14f, -20.5f + sin(t * 5.2f + sd) * 1.8f,
                ze + sd * 7.8f, 3.2f, 0.36f, horn, fin)
            c.localLine(b, 8f, -12.9f, ze + sd * 2.6f, -5f, -15.4f, ze + sd * 8f,
                1.3f, 0.4f, mix(fin, WHITE_ARGB, 0.42f), horn)
            c.localLine(b, 5f, -5.7f, ze + sd * 3f, -4f, -11.5f, ze + sd * 7f, 1.6f, 0.44f, pal[8])
        }

        // 顺切线拖曳的双 S 型丝滑长龙须（随速度滞后波浪）
        for (sd in -1..1 step 2) {
            var x0 = 32f; var y0 = 0.5f; var z0 = sd * 8.0f
            var radius = 2.1f
            for (k in 1..16) {
                val u = k / 16f
                val x1 = 32f - u * (48f + form.softness * 22f) + sin(u * PI.toFloat() * 1.1f) * 10f
                val y1 = 0.5f + u * (16f + pose.rest * 8f + sin(t * 5f - u * 4.6f + sd) * pose.resting(8f, 2f))
                val z1 = sd * (8f + u * (18f - 6f * pose.reach)) + u * (cos(t * 3.8f - u * 3.4f) * 3.5f - 7f * pose.earLag)
                val next = 2.1f - u * 1.52f
                c.localLine(b, x0, y0, z0, x1, y1, z1, radius, next, horn, mix(horn, WHITE_ARGB, u * 0.36f))
                radius = next
                x0 = x1; y0 = y1; z0 = z1
            }
        }

    }
}
