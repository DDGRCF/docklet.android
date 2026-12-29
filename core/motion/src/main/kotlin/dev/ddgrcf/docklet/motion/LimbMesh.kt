package dev.ddgrcf.docklet.motion

import dev.ddgrcf.docklet.motion.FigurineDynamics.*
import dev.ddgrcf.docklet.motion.SculptCanvas.Canvas
import dev.ddgrcf.docklet.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.docklet.motion.SculptCanvas.mix
import kotlin.math.*

/** 肩、肘、腕、掌共用一条变截面曲线。沿骨段传递宽轴，弯肘时不切换横截面的朝向。 */
internal class LimbMesh {
    private companion object {
        const val N = 12
        val u = FloatArray(N) { sin(it * 2.0 * PI / N).toFloat() }
        val v = FloatArray(N) { cos(it * 2.0 * PI / N).toFloat() }
    }

    private var prev = FloatArray(N * 3)
    private var curr = FloatArray(N * 3)
    private var ux = 1f
    private var uy = 0f
    private var uz = 0f
    private var last = 0

    fun start() {
        ux = 1f
        uy = 0f
        uz = 0f
        last = 0
    }

    fun section(
        c: Canvas, x: Float, y: Float, z: Float, dx: Float, dy: Float, dz: Float,
        w: Float, d: Float, color: Int, fur: Boolean = false,
    ) {
        val len = max(1e-4f, sqrt(dx * dx + dy * dy + dz * dz))
        val fx = dx / len; val fy = dy / len; val fz = dz / len
        val project = ux * fx + uy * fy + uz * fz
        ux -= fx * project
        uy -= fy * project
        uz -= fz * project
        val norm = sqrt(ux * ux + uy * uy + uz * uz)
        if (norm < 0.01f) {
            ux = -fy; uy = fx; uz = 0f
        } else {
            ux /= norm; uy /= norm; uz /= norm
        }
        val vx = uy * fz - uz * fy
        val vy = uz * fx - ux * fz
        val vz = ux * fy - uy * fx
        for (i in 0 until N) {
            val a = u[i] * w
            val b = v[i] * d
            val j = i * 3
            curr[j] = x + a * ux + b * vx
            curr[j + 1] = y + a * uy + b * vy
            curr[j + 2] = z + a * uz + b * vz
        }
        if (last != 0) {
            val tip = if (fur) mix(color, WHITE_ARGB, 0.14f) else 0
            for (i in 0 until N) {
                val a = i * 3
                val b = ((i + 1) % N) * 3
                c.quad(prev[a], prev[a + 1], prev[a + 2], last,
                    prev[b], prev[b + 1], prev[b + 2], last,
                    curr[b], curr[b + 1], curr[b + 2], color,
                    curr[a], curr[a + 1], curr[a + 2], color)
                if (fur && i % 2 == 0) {
                    val nx = u[i] * ux + v[i] * vx
                    val ny = u[i] * uy + v[i] * vy
                    val nz = u[i] * uz + v[i] * vz
                    c.furLock(prev[a], prev[a + 1], prev[a + 2],
                        curr[a] + nx, curr[a + 1] + ny, curr[a + 2] + nz,
                        nx, ny, nz, 1.54f, last, tip, i)
                }
            }
        }
        val tmp = prev
        prev = curr
        curr = tmp
        last = color
    }
}

/** 用同一条连续截面从髋下过渡到足跟、脚背和掌底，足尖略向外分开。 */
internal fun Canvas.hindFoot(model: FigurineDynamics, side: Int, leg: RigChain, ch: PixelCharacter) {
    val hx = leg.rootX; val hy = leg.rootY
    val x = leg.x; val y = leg.y; val z = leg.z
    val rabbit = model == BUNNY
    val field = limb.mesh
    val wide = when (model) { PANDA, LION, TIGER -> 10.8f; FOX -> 8.6f; BUNNY -> 9.3f; else -> 9.6f }
    val reach = if (rabbit) 16.8f else 10.6f
    val color = ch.pawArgb
    val coat = when (model) {
        PANDA -> color
        BUNNY -> mix(WHITE_ARGB, ch.paletteArgb[2], 0.19f)
        else -> ch.paletteArgb[1]
    }
    val ankle = mix(coat, color, 0.54f)
    val sole = mix(color, OUTLINE_ARGB, 0.18f)
    val toe = mix(color, WHITE_ARGB, if (model == FOX || model == PANDA) 0.09f else 0.15f)
    val sideToe = mix(color, sole, 0.32f)
    // 膝前缘随骨点伸出。深蹲时限制这圈皮面的高度，避免穿过足背截面。
    val rise = (y - hy).coerceAtLeast(0f)
    val fold = leg.midY.coerceIn(hy + rise * 0.19f, hy + rise * 0.56f)
    fun ring(cx: Float, cy: Float, cz: Float, w: Float, d: Float, shade: Int, fur: Boolean = false) {
        field.section(this, cx, cy, cz, 0f, 1f, 0f, w * wide, d, shade, fur)
    }
    field.start()
    ring(hx * 0.84f, hy - 8f, leg.rootZ, 0f, 0f, coat)
    ring(hx + side * 0.8f, hy - 1.2f, leg.rootZ, if (rabbit) 1.26f else 1.12f, wide * 1.19f, coat)
    ring(leg.midX, fold, leg.midZ * 0.72f + z * 0.12f, 0.95f, wide, coat, true)
    ring(x, y - rise * 0.26f, z + (leg.midZ - z) * 0.31f, 0.8f, wide * 0.82f, ankle)
    ring(x + side * 0.3f, y - rise * 0.11f, z + reach * 0.1f, 0.91f, reach * 0.81f, color, true)
    ring(x + side * 0.5f, y + 1.2f, z + reach * 0.2f, 1f, reach * 0.99f, color)
    ring(x + side * 0.6f, y + 4.6f, z + reach * 0.2f, 0.92f, reach * 0.95f, sideToe)
    ring(x + side * 0.6f, y + 6.5f, z + reach * 0.2f, 0.69f, reach * 0.76f, sole)
    ring(x + side * 0.6f, y + 6.7f, z + reach * 0.2f, 0f, 0f, sole)
    for (i in -1..1) {
        val px = x + side + i * wide * 0.52f
        val pz = z + reach - 0.8f - abs(i) * 1.21f
        solidOval(px, y + 1.14f, pz, wide * 0.41f, 4.65f, 4.9f, if (i == 0) toe else sideToe)
        if (i != 0) {
            val groove = mix(toe, OUTLINE_ARGB, 0.36f)
            val xx = px - i * wide * 0.21f
            line(xx, y - 3.91f, pz - 2f, xx, y, pz + 4.41f, 0.28f, 0.52f, sideToe, groove)
        }
    }
}

internal val FigurineDynamics.palmWidth: Float
    get() = when (this) { BUNNY -> 6.2f; FOX -> 6.75f; TIGER, LION, PANDA -> 8.54f; else -> 7.4f }

internal fun Canvas.forePaw(
    model: FigurineDynamics, side: Int, arm: RigChain, coat: Int, tip: Int, stripe: Int,
) {
    val sx = arm.rootX; val sy = arm.rootY; val sz = arm.rootZ
    val ex = arm.midX; val ey = arm.midY; val ez = arm.midZ
    val x = arm.x; val y = arm.y; val z = arm.z
    val field = limb.mesh
    val wide = model.palmWidth
    val high = mix(coat, tip, 0.46f)
    val dx = x - ex; val dy = y - ey; val dz = z - ez
    val ax = ex - sx; val ay = ey - sy; val az = ez - sz
    field.start()
    field.section(this, sx - side * 9f, sy - 5f, 0f, ax, ay, az, 0f, 0f, coat)
    field.section(this, sx - side * 4f, sy - 2f, sz - 1f, ax, ay, az, wide * 1.32f, wide * 1.16f, coat)
    field.section(this, sx + ax * 0.55f, sy + ay * 0.55f, sz + az * 0.55f, ax, ay, az,
        wide * 1.16f, wide, coat, true)
    field.section(this, ex, ey, ez, x - sx, y - sy, z - sz, wide * 1.11f, wide, coat)
    field.section(this, ex + dx * 0.49f, ey + dy * 0.49f, ez + dz * 0.49f, dx, dy, dz,
        wide * 0.89f, wide * 0.92f, high, true)
    field.section(this, x, y, z, dx, dy, dz, wide * 0.82f, wide * 0.76f, tip)
    field.section(this, x + dx * 0.2f, y + dy * 0.2f, z + dz * 0.2f, dx, dy, dz, 0f, 0f, tip)
    if (model == TIGER) {
        for (i in 0..1) {
            val u = 0.62f + i * 0.34f
            val px = sx + ax * u
            val py = sy + ay * u
            val pz = sz + az * u
            line(px + side * 8f, py - 3.6f, pz + 1f, px + side * 3f, py + 1f, pz + 7.9f,
                1.97f, 0.52f, stripe)
        }
    }
    at(x, y, z, arm.extra(2), 1f, arm.extra(1)) {
        palm(model, wide, arm.extra(0), tip)
    }
}

private fun Canvas.palm(model: FigurineDynamics, wide: Float, raised: Float, tip: Int) {
    val pads = mix(SculptCanvas.PINK_PAD_ARGB, OUTLINE_ARGB, if (model == FOX) 0.38f else 0.08f)
    // 抬手时掌心转向前，静立时收在指腹下方。
    val palm = raised * 1.5f
    val color = mix(tip, WHITE_ARGB, if (model == FOX) 0.05f else 0.25f)
    val sideToe = mix(color, OUTLINE_ARGB, 0.075f)
    solidOval(0f, 1.2f, 1f, wide * 1.12f, wide * 1.08f, wide * 0.96f, tip)
    for (i in -1..1) {
        val px = i * wide * 0.58f
        val py = wide * (0.75f - palm * 0.83f) - abs(i) * (1.02f - raised * 2f)
        val pz = wide * (0.63f + raised * 0.22f) - abs(i) * 0.94f
        solidOval(px, py, pz, wide * 0.45f, wide * 0.56f, wide * 0.56f, if (i == 0) color else sideToe)
        if (raised > 0.01f && model != BUNNY) {
            solidOval(px, py + 0.9f, pz + wide * 0.53f, 1.46f * raised, 1.67f * raised,
                0.6f * raised, pads)
        }
    }
    if (raised > 0.01f && model != BUNNY) {
        solidOval(0f, 2.1f, 1f + wide * 0.94f,
            3.26f * raised, 2.55f * raised, 0.96f * raised, pads)
    }
}
