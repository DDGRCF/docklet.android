package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** 固定在皮肤上的毛囊。按剖面周向编号，视角或时间变化不会重新抽样。 */
private object Follicles {
    const val SIZE = 512
    val x = FloatArray(SIZE) { sin(it * 2.0 * PI / SIZE).toFloat() }
    val z = FloatArray(SIZE) { cos(it * 2.0 * PI / SIZE).toFloat() }
    fun unit(seed: Int): Float {
        val n = (seed xor (seed ushr 15)) * 0x2c1b3c6d
        val mixed = (n xor (n ushr 12)) * 0x297a2d39
        return (mixed ushr 24) / 255f
    }
}

/** 用上下两圈真实皮面定位毛根和毛尖。颊毛向外后方，额毛沿中线分开，颈背和四肢顺势下垂。 */
internal fun Canvas.coatBand(model: FigurineDynamics, part: FurRegion, row: Int, a: FurRing, b: FurRing) {
    val skull = part == FurRegion.SKULL
    val chest = part == FurRegion.CHEST
    val muzzle = part == FurRegion.SNOUT
    val width = (a.width + b.width) * 0.5f
    val depth = (a.depth + b.depth) * 0.5f
    val rise = b.y - a.y
    if (width < 2f || depth < 2f || rise < 0.5f) return
    val fox = model == FigurineDynamics.FOX || model == FigurineDynamics.NINE_TAIL_FOX
    val long = fox || model == FigurineDynamics.LION || model == FigurineDynamics.DOG
    val count = ((width + depth) * when {
        skull -> 1.22f
        chest -> 1.04f
        muzzle -> 0.81f
        else -> 0.63f
    }).toInt().coerceIn(9, 98)
    val seed = 527 * row + 311 * part.ordinal + 181 * model.ordinal
    val phase = Follicles.unit(seed)
    for (i in 0 until count) {
        val id = seed + 97 * i
        val rand = Follicles.unit(id)
        val k = (((i + phase + 0.87f * rand) * Follicles.SIZE / count).toInt()) and 511
        val u = Follicles.x[k]
        val v = Follicles.z[k]
        val dx = u * width
        if (v > 0f) {
            val gap = when {
                skull && row in 3..6 -> 25f
                skull && row < 4 -> 14f
                skull -> 17f
                muzzle -> 7f
                chest && row in 1..3 -> 12f
                else -> 0f
            }
            if (abs(dx) < gap) continue
        }
        val slope = (a.width - b.width) * u * u + (a.depth - b.depth) * v * v
        val tilt = (slope - (b.x - a.x) * u - (b.z - a.z) * v) / rise
        val inv = 1f / sqrt(1f + tilt * tilt)
        val nx = u * inv
        val ny = tilt * inv
        val nz = v * inv
        val view = m20 * nx + m21 * ny + m22 * nz
        if (view < -0.45f) continue
        val cheek = skull && row in 3..7 && v > -0.38f
        val curve = when {
            cheek -> 0.87f
            skull && v > 0f -> 0.57f
            skull -> -0.32f * (u * u + 0.24f)
            else -> 0.24f * u * u
        }
        val drift = (if (u < 0f) -1 else 1) * curve * (0.62f + rand * 0.58f)
        val shift = (drift * 17f + Follicles.unit(id + 17) * 6f - 3f).toInt()
        val end = (k + shift) and 511
        val du = Follicles.x[end]
        val dv = Follicles.z[end]
        val root = 0.04f + 0.72f * Follicles.unit(id + 19)
        val tip = root + (1.03f - root) * (0.62f + 0.53f * rand) +
            if (cheek && long) 0.25f else 0f
        val lift = (if (cheek && long) 2.25f else if (chest) 0.92f else 0.64f) * (0.55f + rand * 0.72f)
        val x = a.x + a.width * u + (b.x - a.x + (b.width - a.width) * u) * root + nx * 0.19f
        val y = a.y + rise * root + ny * 0.19f
        val z = a.z + a.depth * v + (b.z - a.z + (b.depth - a.depth) * v) * root + nz * 0.19f
        val tx = a.x + a.width * du + (b.x - a.x + (b.width - a.width) * du) * tip + nx * lift
        val ty = a.y + rise * tip + ny * lift
        val tz = a.z + a.depth * dv + (b.z - a.z + (b.depth - a.depth) * dv) * tip + nz * lift
        val base = if (v > if (chest) 0.76f else 0.56f) mix(a.bib, b.bib, 0.48f) else mix(a.color, b.color, 0.48f)
        val strand = (if (long) 1.27f else 1.06f) * (0.53f + 0.61f * rand)
        val light = mix(base, WHITE_ARGB, 0.08f + 0.15f * rand)
        if ((cheek || chest && v > 0.63f) && i % 3 == 0 && !muzzle) {
            furLock(x, y, z, tx, ty, tz, nx, ny, nz, strand * 1.34f, base, light, id)
        } else {
            // 细针毛沿周向展开根部，前端收为一点，背光时轮廓仍保留真实毛尖。
            val shadow = mix(base, OUTLINE_ARGB, 0.025f + 0.065f * rand)
            val wx = strand * v
            val wz = -strand * u
            tri(x - wx, y, z - wz, shadow, x + wx, y, z + wz, base, tx, ty, tz, light)
        }
    }
}
