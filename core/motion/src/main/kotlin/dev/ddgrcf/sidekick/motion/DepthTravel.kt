package dev.ddgrcf.sidekick.motion

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 屏幕法线上的惯性只决定退几步。身体走完当前步再停，弹簧反向时不会瞬间穿回前景。
 * 由传感器按时间推进，所有可见角色共享路程，不受列表绘制帧率影响。
 */
class DepthTravel {
    private var target = 0
    private var steps = 0f
    private var hold = 0f
    private var lean = 0f

    val depth: Float get() = lean - steps * STEP

    fun reset() {
        target = 0
        steps = 0f
        hold = 0f
        lean = 0f
    }

    /** 与惯性弹簧一起按至多 8 ms 的小步长推进。 */
    fun advance(inertia: Float, dt: Float) {
        val request = when {
            inertia < -0.55f -> 2
            inertia < -0.16f -> 1
            else -> 0
        }
        if (request > 0) {
            target = maxOf(target, request)
            hold = 0.16f
        }
        when {
            steps < target -> {
                val duration = if (target == 2) 0.16f else 0.22f
                steps = minOf(target.toFloat(), steps + dt / duration)
            }
            hold > 0f -> hold -= dt
            else -> {
                target = 0
                steps = maxOf(0f, steps - dt / 0.25f)
            }
        }
        // 朝屏幕靠近只探身。刹车的反向脉冲不能和退步相抵消。
        val forward = if (steps > 0f) 0f else inertia.coerceIn(0f, 1f) * 0.24f
        lean += (forward - lean) * dt * 12f
        if (abs(lean) < 0.001f) lean = 0f
    }

    internal companion object { const val STEP = 0.36f }
}

/** 以路程驱动关节。退步时悬空脚往后摆，回程相位倒放，两脚在整步处落地。 */
internal fun StackPose.withRetreat(id: String, input: StackInteraction): StackPose {
    if (input.depth >= 0f || input.clingPaws != 0 || airborne > 0f || travelPhase >= 0f) return this
    val steps = (-input.depth / DepthTravel.STEP).coerceAtMost(2f)
    val phase = steps * PI.toFloat()
    val lift = sin(phase)
    val shift = (1f - cos(phase)) * 0.5f
    val distance = steps * 0.5f
    return when (Locomotion.of(id)) {
        Locomotion.FLIGHT -> copy(
            pitch = pitch + 0.12f * distance,
            neck = neck - 0.12f * distance,
            roll = roll + 0.09f * lift,
            bobY = bobY - 1.6f * distance,
        )
        Locomotion.WATER -> copy(
            neck = neck + lift * 0.16f,
            earLag = (earLag + 0.48f * lift).coerceIn(-1f, 1f),
            roll = roll + 0.10f * lift,
        )
        Locomotion.GROUND -> {
            if (id.startsWith("head_") || id == "cube_core" || id == "cube_astro" ||
                rest > 0.5f || abs(stride) + abs(stepLift) > 0.01f) return this
            copy(stride = -0.66f * shift, stepLift = 0.76f * lift,
                roll = roll + 0.06f * lift)
        }
    }
}
