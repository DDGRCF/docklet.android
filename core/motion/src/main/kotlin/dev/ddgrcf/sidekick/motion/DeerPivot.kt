package dev.ddgrcf.sidekick.motion

import kotlin.math.abs
import kotlin.math.sign

/** 以实际转过的弧度推进对角步。步相不依赖帧率、动作时钟或绘制顺序。 */
internal class DeerPivot(travel: Float, turning: Float) {
    companion object {
        const val STEP = 0.40f
        // 每对蹄摆动不到半个周期。交接时有一小段四蹄同时着地。
        private const val SWING = 0.45f
    }

    private val phase = (travel % (2f * STEP)) / STEP
    private val direction = sign(turning)
    // 极小的方向调整只转头和移重心，减速后逐渐收蹄。
    val weight = smooth(abs(turning) / 0.42f)

    private fun smooth(x: Float): Float {
        val u = x.coerceIn(0f, 1f)
        return u * u * (3f - 2f * u)
    }

    // 零点为该对蹄抬到最高处，前右后左与前左后右相差一步。
    private fun distance(diagonal: Int) = when {
        diagonal < 0 -> phase - 1f
        phase > 1f -> phase - 2f
        else -> phase
    }

    /** 只有摆动期才更换地面目标。支撑期的局部反向转角刚好抵消躯干的转角。 */
    fun contactYaw(diagonal: Int): Float {
        val d = distance(diagonal)
        val transfer = smooth(0.5f + d / (2f * SWING))
        return direction * weight * STEP * (2f * transfer - 1f - d)
    }

    fun lift(diagonal: Int): Float {
        val d = distance(diagonal) / SWING
        val h = (1f - d * d).coerceAtLeast(0f)
        return weight * h * h
    }

    private val transfer = lift(-1) - lift(1)

    /** 肩部向承重前蹄靠拢，骨盆向对侧后蹄靠拢。 */
    fun lateral(x: Float): Float = transfer * (0.7f + 1.6f * ((x + 4f) / 28f).coerceIn(-1f, 1f))
}
