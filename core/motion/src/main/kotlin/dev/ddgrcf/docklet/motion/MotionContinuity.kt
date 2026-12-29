package dev.ddgrcf.docklet.motion

import kotlin.math.abs
import kotlin.math.exp

/**
 * 一条会话时间线只在这里保存最终姿态。场景和物种动作已经进入同一组通道，
 * 打断时继承上帧位置和速度。表情、任务、粒子时钟及传感器读数始终取当前帧。
 */
internal class MotionContinuity(private val body: CompanionBody) {
    private val sequence = FloatArray(25)
    private val duration = when {
        body.mode == Locomotion.WATER -> 260f
        body.mode == Locomotion.FLIGHT -> 218f
        body.build == BodyShape.BLOCK -> 144f
        body.build == BodyShape.HEAD -> 156f
        body.physique == Physique.STURDY -> 220f
        else -> 184f
    }
    private var lastAt = -1L
    private var last: StackPose? = null
    private var previous: StackPose? = null
    private var spacing = 0L
    private var start = 0L
    private var span = 0f
    private var origin: StackPose? = null
    private var tangent: StackPose? = null
    private var tangentMs = 0L

    fun step(goal: StackPose, now: Long): StackPose {
        val target = body.articulate(goal, sequence)
        val dt = now - lastAt
        val old = last
        val reset = old == null || dt !in 0L..600L
        // 接触约束必须当帧生效。松开时从真实的接触姿态收势。
        if (reset || goal.gripping || goal.slipPhase != 0f) {
            origin = null
            tangent = null
        } else if (old.clip != goal.clip || old.laptop != goal.laptop || old.scene?.state != goal.scene?.state ||
            old.gripping || old.slipPhase != 0f) {
            origin = old
            tangent = if (dt <= 140L) previous else null
            tangentMs = spacing
            // 列表打盹时可能隔数百毫秒才采样。只计入一帧，避免唤醒直接跳到动作末尾。
            start = maxOf(lastAt, now - 40L)
            span = if (goal.clip == body.signature) 110f else duration
        }
        val from = origin
        val elapsed = (now - start).toFloat()
        val pose = if (from != null && elapsed in 0f..<span) {
            val u = elapsed / span
            val prior = tangent
            // 三次 Hermite 起点切线。低频或同一时刻的样本不估计速度。
            val k = if (prior != null && tangentMs in 8L..140L)
                (elapsed / tangentMs).coerceAtMost(2f) * (1f - u) * (1f - u) else 0f
            val blended = PixelStack.lerpPose(from, target, u)
            val before = prior ?: from
            fun carry(a: Float, b: Float, limit: Float) = ((a - b) * k).coerceIn(-limit, limit)
            blended.copy(
                yaw = blended.yaw + (PixelStack.wrapAngle(from.yaw - before.yaw) * k).coerceIn(-0.12f, 0.12f),
                roll = blended.roll + (PixelStack.wrapAngle(from.roll - before.roll) * k).coerceIn(-0.06f, 0.06f),
                neck = blended.neck + carry(from.neck, before.neck, 0.06f),
                bobY = blended.bobY + carry(from.bobY, before.bobY, 1.2f),
                pawL = (blended.pawL + carry(from.pawL, before.pawL, 0.45f)).coerceIn(0f, 5.2f),
                pawR = (blended.pawR + carry(from.pawR, before.pawR, 0.45f)).coerceIn(0f, 5.2f),
                balanceX = target.balanceX, balanceY = target.balanceY, depth = target.depth,
                settling = true,
            )
        } else {
            origin = null
            tangent = null
            target
        }
        // 掌根用抬手速度驱动并独立回弹，时间常数用秒表示，不受列表帧率影响。
        fun wrist(value: Float, prev: Float, next: Float): Float {
            if (reset || goal.gripping || goal.slipPhase != 0f) return 0f
            if (dt == 0L) return value
            val speed = ((next - prev) * 72f / dt).coerceIn(-1f, 1f)
            val current = speed + (value - speed) * exp(-dt / 78f)
            return if (abs(current) < 0.0001f) 0f else current
        }
        val result = when {
            body.build == BodyShape.FIGURINE && body.footwork == Footwork.PIVOT && old != null ->
                pose.copy(articulated = true, wristL = wrist(old.wristL, old.pawL, pose.pawL),
                    wristR = wrist(old.wristR, old.pawR, pose.pawR))
            (body.footwork == Footwork.PAWS || body.slot == 16) && pose.taskWeight > 0f && !pose.gripping -> {
                // 左右爪的独立弹簧可能同时留有余速。只保留高度差，让支撑爪先落稳。
                val lift = minOf(pose.pawL, pose.pawR) * pose.taskWeight
                pose.copy(articulated = true, pawL = pose.pawL - lift, pawR = pose.pawR - lift)
            }
            pose.articulated -> pose
            else -> pose.copy(articulated = true)
        }
        if (dt > 0L || reset) {
            previous = if (reset) null else old
            spacing = if (reset) 0L else dt
        }
        last = result
        lastAt = now
        return result
    }
}
