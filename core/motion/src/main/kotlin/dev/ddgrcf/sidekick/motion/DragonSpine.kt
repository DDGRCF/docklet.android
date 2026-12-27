package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Basis3
import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import dev.ddgrcf.sidekick.motion.growth.Evolution
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val TAU = 6.2831855f
private const val TRACK_SIZE = 3 + 4 * 257
private const val TRACK_AT = 439

/** 各品种的巡游尺寸。每条闭环轨迹只建一次弧长表，绘制时由 Rust 按路程插值。 */
internal enum class DragonFlight(
    val joints: Int, val thickness: Float, val headScale: Float, val speed: Float, val step: Float,
    val cadence: Float, val dive: Float, val rise: Float, val bank: Float,
) {
    AZURE(28, 0.96f, 1.065f, 0.72f, 0.135f, 1.46f, 58f, 11f, 0.44f),
    EMBER(27, 1.04f, 1.09f, 0.92f, 0.155f, 1.74f, 39f, 17f, 0.53f),
    FROST(29, 0.90f, 1.045f, 0.56f, 0.165f, 1.22f, 29f, 8f, 0.62f),
    STORM(28, 0.95f, 1.025f, 1.15f, 0.140f, 2.24f, 48f, 12f, 0.68f);

    val track by lazy {
        FloatArray(TRACK_SIZE).also {
            it[0] = ordinal.toFloat()
            it[1] = step
            NativeRig.solve(34, it)
        }
    }
    val length get() = track[2]
}

/** 各画布复用工作区，只在切换品种时替换静态轨迹。关节、腹向、爪腕和尾羽均由同一帧姿态求得。 */
internal class DragonSpine {
    companion object {
        const val SIDES = 18
        val radial = FloatArray(SIDES) { cos(it * PI * 2 / SIDES).toFloat() }
        val lateral = FloatArray(SIDES) { sin(it * PI * 2 / SIDES).toFloat() }
    }

    private var path: DragonFlight? = null
    val rig by lazy(LazyThreadSafetyMode.NONE) { FloatArray(TRACK_AT + TRACK_SIZE) }
    val points = Array(DragonFlight.entries.maxOf { it.joints }) { Vec3() }
    val look = Vec3()
    val ringA = Array(SIDES) { Vec3() }
    val ringB = Array(SIDES) { Vec3() }

    fun solve(c: Canvas, flight: DragonFlight, pose: StackPose, form: Evolution? = null) {
        val d = rig
        d.curvePose(pose, form, flight = true)
        d[30] = (pose.orbitSec * flight.speed * 1.15f) % TAU
        if (path != flight) {
            flight.track.copyInto(d, TRACK_AT)
            d[31] = flight.joints.toFloat()
            d[32] = flight.speed
            d[33] = flight.cadence
            d[34] = flight.dive
            d[35] = flight.rise
            d[36] = flight.bank
            d[47] = flight.thickness
            path = flight
        }
        d[37] = c.m20
        d[38] = c.m21
        d[39] = c.m22
        NativeRig.solve(30, d)
        look.set(d[40], d[41], d[42])
        for (i in 0 until flight.joints) {
            val at = 48 + i * 12
            points[i].set(d[at], d[at + 1], d[at + 2])
        }
    }

    fun frame(i: Int) = basis(48 + i * 12, 1f)
    // 细长躯干的龙也需要露出颊部。眼窝、颌骨与吐息起点沿用同一头骨尺度。
    fun head(flight: DragonFlight) = basis(427, flight.headScale)

    private fun basis(at: Int, scale: Float): Basis3 {
        val d = rig
        return Basis3(
            d[at], d[at + 1], d[at + 2],
            d[at + 3], d[at + 4], d[at + 5],
            d[at + 6], d[at + 7], d[at + 8],
            d[at + 9], d[at + 10], d[at + 11], scale,
        )
    }
}
