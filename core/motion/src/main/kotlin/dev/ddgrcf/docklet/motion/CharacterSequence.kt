package dev.ddgrcf.docklet.motion

import kotlin.math.abs

/** 在投影前把招牌或空闲小动作送进同一套骨架，触摸、移动、转场和侧滑优先。 */
internal fun CompanionBody.articulate(p: StackPose, values: FloatArray): StackPose {
    if (p.articulated) return p
    if (slot in 36..44 || p.slipPhase != 0f || p.gripping || p.motionScale <= 0f) return p
    val skill = p.clip == signature
    if (!skill && (p.rest > 0.05f || p.clip != "idle" || p.orbitClock < 0f || p.idleWeight <= 0f ||
        p.scene?.let { it.state != CompanionState.FREE || it.release != null } == true ||
        p.burstProgress > 0f || p.fxMark != null || p.travelPhase >= 0f)) return p
    values[0] = slot.toFloat()
    values[1] = if (skill) (p.elapsedSec * 1000f / PixelStack.clipDurationMs(signature)).coerceIn(0f, 1f)
        else p.orbitClock
    values[2] = if (skill) 1f else 0f
    // 场景控制转身与落脚。平稳时允许局部小动作，换步或被用户拉动时渐退。
    val energy = if (skill) p.motionScale else {
        val input = maxOf(abs(p.scene?.turning ?: 0f), 1.8f * abs(p.balanceX), 1.8f * abs(p.balanceY))
        (1.75f * p.idleWeight).coerceAtMost(1f) * (1f - input).coerceAtLeast(0f)
    }
    values[3] = energy.coerceIn(0f, 1f)
    values[4] = p.yaw
    values[5] = p.pitch
    values[6] = p.roll
    values[7] = p.neck
    values[8] = p.gazeX
    values[9] = p.bobY
    values[10] = p.shakeX
    values[11] = p.compress
    values[12] = p.reach
    values[13] = p.pawL
    values[14] = p.pawR
    values[15] = p.pawIn
    values[16] = p.earLeft
    values[17] = p.earRight
    values[18] = p.earLag
    values[19] = p.airborne
    values[20] = p.squash
    NativeRig.solve(9, values)
    if (values[3] == 0f) return p
    return p.copy(
        yaw = values[4], pitch = values[5], roll = values[6], neck = values[7], gazeX = values[8],
        bobY = values[9], shakeX = values[10], compress = values[11], reach = values[12],
        pawL = values[13], pawR = values[14], pawIn = values[15], earLeft = values[16],
        earRight = values[17], earLag = values[18], airborne = values[19], squash = values[20],
        headLift = values[21], headNod = values[22], tailSwing = values[23], chestDrop = values[24],
        articulated = true,
    )
}
