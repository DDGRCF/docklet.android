package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.growth.Evolution

/** curve_rig.rs 共用的姿态输入。每种骨链的附加参数、静态截面和结果从第 32 个下标开始。 */
internal fun FloatArray.curvePose(p: StackPose, form: Evolution? = null, flight: Boolean = false) {
    val scene = p.scene
    this[0] = p.animSec
    this[1] = p.rest
    this[2] = p.reach
    this[3] = p.depth
    this[4] = if (scene?.action == (if (flight) SceneAction.GLIDE else SceneAction.SWIM)) scene.intensity else 0f
    this[5] = if (scene?.action == (if (flight) SceneAction.BANK else SceneAction.DIVE)) scene.intensity else 0f
    this[6] = scene?.seconds ?: 0f
    this[7] = scene?.turning ?: 0f
    this[8] = scene?.turnBank ?: 0f
    this[9] = scene?.turnLag ?: 0f
    this[10] = p.balanceX
    this[11] = p.balanceY
    this[12] = p.motionScale
    this[13] = p.excitement
    this[14] = p.focus
    this[15] = p.pawL
    this[16] = p.pawR
    this[17] = p.compress
    this[18] = form?.strength ?: 0f
    this[19] = form?.reach ?: 0f
    this[20] = form?.softness ?: 0f
    this[21] = scene?.facing ?: 0f
    this[22] = p.gazeX
    this[23] = p.gazeZ
    this[24] = p.neck
    this[25] = p.earLag
    this[26] = p.stride
    this[27] = p.stepLift
    this[28] = p.airborne
    this[29] = p.idleWeight
}
