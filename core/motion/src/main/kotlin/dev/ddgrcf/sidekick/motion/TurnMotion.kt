package dev.ddgrcf.sidekick.motion

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min

/**
 * 躯干转向和惯性使用同一个时钟。只从实际转角计步，手机侧倾仅对翼、尾、耳等产生短暂牵引。
 * 角度用弧度，内部速度用弧度/毫秒。切换目标保留当前速度，避免刚转向一侧就瞬间反转。
 */
internal class TurnMotion(mode: Locomotion) {
    private val followMs = when (mode) {
        Locomotion.GROUND -> 85f
        Locomotion.FLIGHT -> 115f
        Locomotion.WATER -> 145f
    }
    private var time = 0L
    private var start = 0L
    private var duration = 1f
    private var origin = 0f
    private var initialSpeed = 0f
    private var speed = 0f
    private var balance: Float? = null
    private var path = 0.0
    private var bank = 0f
    private var lag = 0f

    var target = 0f
        private set
    var angle = 0f
        private set
    val turning get() = (speed * 400f).coerceIn(-1f, 1f)
    val turnTravel get() = path.toFloat()
    val turnLag get() = lag.coerceIn(-0.45f, 0.45f)
    val turnBank get() = bank.coerceIn(-1f, 1f)

    fun reset(now: Long, balanceX: Float?) {
        time = now
        start = now
        target = 0f
        angle = 0f
        origin = 0f
        initialSpeed = 0f
        speed = 0f
        path = 0.0
        bank = 0f
        lag = 0f
        balance = balanceX
    }

    fun aim(destination: Float, leisure: Boolean) {
        origin = angle
        initialSpeed = speed
        target = destination
        start = time
        val arc = abs(destination - angle)
        duration = if (leisure) 520f + arc * 435f else 260f + arc * 250f
    }

    private fun sample(elapsed: Float) {
        if (elapsed >= duration) {
            angle = target
            speed = 0f
            return
        }
        val u = elapsed / duration
        val v = 1f - u
        // 三次缓动叠加短时刹车项。起点角速度等于被打断的速度，终点位移和速度均无残差。
        val braking = if (initialSpeed == 0f) 0f else initialSpeed * exp(-elapsed / 110f)
        angle = origin + (target - origin) * u * u * (3f - 2f * u) + braking * elapsed * v * v
        speed = (target - origin) * (6f * u * v) / duration +
            braking * v * ((1f - elapsed / 110f) * v - 2f * u)
    }

    fun advance(now: Long, balanceX: Float?) {
        if (now <= time) return
        if (angle == target && speed == 0f && bank == 0f && lag == 0f && balance == balanceX) {
            time = now
            return
        }
        // 首次订阅、传感器关闭或长时间没有采样时先对齐基准，避免把握持角度当成撞击。
        val lastBalance = balance
        val tiltRate = if (balanceX != null && lastBalance != null && now - time <= 350L)
            (balanceX - lastBalance) * 0.20f / (now - time) else 0f
        balance = balanceX
        // 反转点可能在两帧之间。分段积分绝对弧长，避免低帧率把反向走过的路抵消。
        while (time < now) {
            val next = min(now, time + 12L)
            val dt = (next - time).toFloat()
            val last = angle
            sample((next - start).toFloat())
            val delta = angle - last
            path += abs(delta)
            val rate = delta / dt + tiltRate
            bank += (rate * 400f - bank) * (1f - exp(-dt / followMs))
            val trailMs = followMs * 1.55f
            lag += (rate * trailMs - lag) * (1f - exp(-dt / trailMs))
            time = next
        }
        if (abs(bank) < 0.0001f) bank = 0f
        if (abs(lag) < 0.0001f) lag = 0f
    }
}

/** 专用骨架直接读取转弯信号。其余伙伴让耳朵和头饰沿旧方向摆动，只有有脚的地面伙伴换步。 */
internal fun StackPose.withTurnSupport(id: String, frame: SceneFrame): StackPose {
    if (HiResSculpt.isPureCreature(id) && id != "nine_tail_fox") return copy(scene = frame)
    val lag = (earLag - frame.turnLag * 0.56f * (1f - rest)).coerceIn(-1f, 1f)
    val canStep = frame.turning != 0f && rest < 0.5f && airborne == 0f && travelPhase < 0f &&
        abs(stepLift) + abs(stride) < 0.01f && depth >= 0f &&
        !HiResSculpt.isCubeHead(id) && Locomotion.of(id) == Locomotion.GROUND
    if (!canStep) return copy(scene = frame, earLag = lag)
    // 用转过的弧长安排左右脚，相同朝向变化在不同帧率下有相同的支撑脚。
    val phase = frame.turnTravel * if (HiResSculpt.isBlockChar(id)) 4.2f else 5.2f
    val weight = abs(frame.turning) * (1f - rest)
    return copy(
        scene = frame,
        earLag = lag,
        stepLift = kotlin.math.sin(phase) * weight * 0.64f,
        stride = -kotlin.math.sin(phase * 2f) * frame.turning * 0.34f * (1f - rest),
    )
}
