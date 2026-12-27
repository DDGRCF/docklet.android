package dev.ddgrcf.sidekick.motion

import kotlin.math.abs

/** 身体先受力，爪子和耳朵有各自的滞后。抓边、触摸及正在执行的动作保留手势控制权。 */
internal fun StackPose.reactToMotion(input: StackInteraction, freePaws: Boolean): StackPose {
    val x = input.driftX.coerceIn(-1f, 1f)
    val y = input.driftY.coerceIn(-1f, 1f)
    val z = input.depth.coerceIn(-1f, 1f)
    val grasp = input.catchReach.coerceIn(0f, 1f)
    if (maxOf(abs(x), abs(y), abs(z), grasp) < 0.001f) return this
    val recoil = (-z).coerceAtLeast(0f)
    val brace = maxOf(grasp, abs(x) * 0.58f, abs(y) * 0.48f)
    val hands = freePaws && input.clingPaws == 0
    val catching = if (hands) grasp else 0f
    val lift = catching * 4.8f
    return copy(
        depth = z,
        shakeX = shakeX + 3.5f * x,
        bobY = bobY + y * 3f - recoil * 1.5f,
        pitch = (pitch + z * 0.08f + y * 0.10f).coerceIn(0.08f, 0.62f),
        roll = roll + x * 0.18f,
        squash = (squash * (1f - 0.025f * recoil + y * 0.05f)).coerceIn(0.74f, 1.24f),
        pawL = if (hands) maxOf(pawL, lift + 2.8f * x.coerceAtLeast(0f)) else pawL,
        pawR = if (hands) maxOf(pawR, lift + 2.8f * (-x).coerceAtLeast(0f)) else pawR,
        pawIn = maxOf(pawIn, catching * 0.85f),
        reach = maxOf(reach, catching),
        compress = maxOf(compress, recoil * 0.32f, y.coerceAtLeast(0f)),
        earLeft = earLeft - brace * 0.44f - x * 0.25f,
        earRight = earRight - brace * 0.44f + x * 0.25f,
        earLag = (earLag + x * 0.8f).coerceIn(-1f, 1f),
        surprisedMouth = surprisedMouth || (hands && brace > 0.62f),
    )
}

/** 一条时间线只触发一次侧滑。8 号解算保留连续进度，跨页面复用已解算的姿态。 */
internal class SlipReaction(private val slot: Int) {
    private val frame = FloatArray(29)
    private var previous = -1L

    fun apply(pose: StackPose, input: CompanionInput, now: Long): StackPose {
        val motion = input.motion
        val surprise = input.action == "surprised" || input.gesture.surprised
        val idle = input.action == "idle"
        val elapsed = now - previous
        val reset = previous < 0 || elapsed !in 0L..600L
        previous = now
        // 抓边与触摸独占支撑点。停止监听或从后台回来不补播旧的滑移。
        if (reset) frame.fill(0f, 8, 15)
        val interrupted = input.activity != CompanionState.FREE || (!idle && !surprise) ||
            (motion == null && !surprise) || (motion?.clingPaws ?: 0) in 1..3 ||
            input.gesture.tapProgress > 0f || input.gesture.sendProgress > 0f ||
            input.gesture.enterProgress < 1f || pose.burstProgress > 0f || (pose.fxMark != null && !surprise)
        // 插播动作时停止绘制滑痕。已有方向锁仍需观察手机是否回正。
        if (interrupted && (frame[8] == 0f || motion == null)) {
            if (frame[13] != 0f) frame.fill(0f, 8, 15)
            return pose
        }
        val force = motion ?: input.gesture
        if (frame[13] == 0f && !surprise && force.clingPaws == 0 &&
            force.physicsSquash == 1f && abs(force.tiltX) + abs(force.driftX) < 0.20f) return pose

        frame[0] = slot.toFloat()
        frame[1] = if (reset) 0f else elapsed.toFloat() / 1000f
        frame[2] = force.tiltX
        frame[3] = force.driftX
        frame[4] = if (force.clingPaws == 4) 1f else 0f
        if (interrupted) {
            frame[5] = -1f
            NativeRig.solve(8, frame)
            return pose
        }
        frame[5] = if (surprise) 1f else 0f
        frame[6] = if (force.clingPaws == 0) (1f - force.physicsSquash) / 0.22f else 0f
        frame[7] = force.tiltY
        // 8..14 保存受力、滞后、滑移进度和瞬时表情。
        frame[15] = pose.pitch
        frame[16] = pose.roll
        frame[17] = pose.bobY
        frame[18] = pose.neck
        frame[19] = pose.earLag
        frame[20] = pose.earLeft
        frame[21] = pose.earRight
        frame[22] = pose.pawL
        frame[23] = pose.pawR
        frame[24] = pose.pawIn
        frame[25] = pose.compress
        frame[26] = pose.reach
        frame[27] = pose.excitement
        frame[28] = pose.squash
        NativeRig.solve(8, frame)
        if (frame[13] == 0f) return pose
        return pose.copy(
            slipPhase = frame[9], surprisedMouth = pose.surprisedMouth || frame[14] > 0f,
            pitch = frame[15], roll = frame[16], bobY = frame[17], neck = frame[18],
            earLag = frame[19], earLeft = frame[20], earRight = frame[21],
            pawL = frame[22], pawR = frame[23], pawIn = frame[24],
            compress = frame[25], reach = frame[26], excitement = frame[27], squash = frame[28],
        )
    }
}
