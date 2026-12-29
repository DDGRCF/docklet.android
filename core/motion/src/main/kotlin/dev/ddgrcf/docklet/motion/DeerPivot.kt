package dev.ddgrcf.docklet.motion

import dev.ddgrcf.docklet.motion.SculptCanvas.Basis3
import dev.ddgrcf.docklet.motion.SculptCanvas.Vec3
import kotlin.math.PI

/** 转身步长按弧度。躯干和四肢在 deer.rs 内使用同一帧的触地相位。 */
internal class DeerPivot {
    companion object { const val STEP = 0.40f }
    val data = FloatArray(76)
    fun update(p: StackPose, rig: HeadRig) {
        val scene = p.scene
        val d = data
        d[0] = p.animSec
        d[1] = p.stride
        d[2] = p.stepLift
        d[3] = p.airborne
        d[4] = p.rest
        d[5] = p.feeding.coerceIn(0f, 1f)
        d[6] = if (p.feeding > 0f) p.elapsedSec else scene?.seconds ?: 0f
        d[7] = (scene?.intensity ?: 0f).coerceIn(0f, 1f)
        d[8] = scene?.facing ?: (PI.toFloat() * 0.5f)
        d[9] = scene?.turning ?: 0f
        d[10] = scene?.turnLag ?: 0f
        d[11] = scene?.turnTravel ?: 0f
        d[12] = p.idleWeight
        d[13] = p.depth
        d[14] = p.reach
        d[15] = p.balanceX
        d[16] = p.balanceY
        d[17] = p.compress
        d[18] = p.focus
        d[19] = p.gazeX
        d[20] = p.gazeZ
        d[21] = p.neck
        d[22] = when (scene?.action) {
            SceneAction.GRAZE -> 1f
            SceneAction.FORAGE -> 2f
            SceneAction.LOOKOUT -> 3f
            else -> 0f
        }
        d[23] = STEP
        d[24] = p.earLeft
        d[25] = p.earRight
        d[26] = p.earLag
        d[27] = rig.side.toFloat()
        d[28] = rig.pullX
        d[29] = rig.pullUp
        d[30] = scene?.postureTurn ?: 0f
        NativeRig.solve(4, d)
    }

    fun head() = Basis3.fromForward(Vec3(data[13], data[14], data[15]),
        Vec3(data[16], data[17], data[18]), bankRad = data[19])

    fun lateral(x: Float) = data[3] * (0.7f + 1.6f * ((x + 4f) / 28f).coerceIn(-1f, 1f))
}
