package dev.ddgrcf.sidekick.ui

import kotlin.math.abs
import kotlin.math.exp
import kotlin.random.Random

/** 一个伙伴只抽一次响应参数。保留原始重力和动作阈值，不往传感器数据中逐帧加噪声。 */
internal class AvatarResponse(seed: Int) {
    private val random = Random(seed)
    private fun vary(amount: Float) = 1f + (2f * random.nextFloat() - 1f) * amount

    val lean = vary(0.16f)
    val tempo = vary(0.14f)
    private val nod = vary(0.14f)
    private val sway = vary(0.18f)
    private val reach = vary(0.16f)
    private val followMs = 22f + 52f * random.nextFloat()
    private val settleMs = 42f + 62f * random.nextFloat()
    private var at = -1L
    private var previous = GravitySample()

    fun reset() {
        at = -1L
        previous = GravitySample()
    }

    /** 同一帧只能由时间线推进。长时间离开后直接采用新姿态，不补算离屏期间的惯性。 */
    fun sample(raw: GravitySample, now: Long): GravitySample {
        val dt = now - at
        if (at >= 0 && dt <= 0) return previous
        val snap = at < 0 || dt > 350
        at = now
        val follow = if (snap) 1f else 1f - exp(-dt / followMs)
        val settle = if (snap) 1f else 1f - exp(-dt / settleMs)
        fun approach(old: Float, target: Float): Float {
            val goal = target.coerceIn(-1f, 1f)
            if (snap || abs(goal - old) < 0.001f) return goal
            val k = if (abs(goal) < abs(old) && old * goal >= 0f) settle else follow
            return old + (goal - old) * k
        }
        val old = previous
        // 退步终点是整数步。只改变到达时间，避免回稳后有一只脚一直悬空。
        return raw.copy(
            tiltX = approach(old.tiltX, raw.tiltX * lean),
            tiltY = approach(old.tiltY, raw.tiltY * nod),
            driftX = approach(old.driftX, raw.driftX * sway),
            driftY = approach(old.driftY, raw.driftY * sway),
            depth = approach(old.depth, if (raw.depth < 0f) raw.depth else raw.depth * reach),
            catchReach = approach(old.catchReach, raw.catchReach * reach),
            jerkX = raw.jerkX * sway, jerkY = raw.jerkY * sway,
        ).also { previous = it }
    }

    /** 合成层可先跟随新输入，再由已绘制的关节追上。这里不能推进时间或消费随机数。 */
    fun liveOffset(raw: GravitySample, body: GravitySample, grip: AvatarPhysicsOutput?) =
        if (grip != null) raw.sessionOffset(grip) else body.copy(
            tiltX = (raw.tiltX * lean + body.tiltX) * 0.5f,
            tiltY = (raw.tiltY * nod + body.tiltY) * 0.5f,
            driftX = (raw.driftX * sway + body.driftX) * 0.5f,
            driftY = (raw.driftY * sway + body.driftY) * 0.5f,
        ).sessionOffset(null)
}
