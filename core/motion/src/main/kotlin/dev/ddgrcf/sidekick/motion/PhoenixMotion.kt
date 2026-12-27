package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import dev.ddgrcf.sidekick.motion.growth.Evolution
import kotlin.math.roundToInt

/** 与 phoenix.rs 共用布局。一次取得头颈、左右翼、踝爪以及五条尾羽轴的完整姿态。 */
internal class PhoenixMotion(p: StackPose, form: Evolution, private val d: FloatArray = FloatArray(SIZE)) {
    companion object { const val SIZE = 368 }
    init {
        val scene = p.scene
        d[0] = p.animSec
        d[1] = p.rest
        d[2] = p.reach
        d[3] = p.depth
        d[4] = if (scene?.action == SceneAction.GLIDE) scene.intensity else 0f
        d[5] = if (scene?.action == SceneAction.BANK) scene.intensity else 0f
        d[6] = scene?.seconds ?: 0f
        d[7] = scene?.turning ?: 0f
        d[8] = scene?.turnBank ?: 0f
        d[9] = scene?.turnLag ?: 0f
        d[10] = p.balanceX
        d[11] = p.balanceY
        d[12] = p.motionScale
        d[13] = p.excitement
        d[14] = p.focus
        d[15] = p.pawL
        d[16] = p.pawR
        d[17] = form.maturity
        d[18] = form.strength
        d[19] = form.reach
        d[20] = form.softness
        d[21] = scene?.facing ?: 0f
        d[22] = p.gazeX
        d[23] = p.gazeZ
        d[24] = p.neck
        d[25] = p.earLag
        d[26] = form.crest
        NativeRig.solve(3, d)
    }

    private fun point(at: Int, out: Vec3 = Vec3()) = out.set(d[at], d[at + 1], d[at + 2])
    val phase = d[0]
    val power = d[1]
    val lift = d[2]
    val y = d[3]
    val steering = d[4]
    val tuck = d[5]
    val head = point(7)
    val front = point(338)
    val down = point(341)
    val across = point(344)
    fun crest(i: Int) = point(347 + 3 * i)
    fun sideTail(side: Int, i: Int) = point(356 + 3 * (side + 1 + i))
    val feetY = d[12]
    fun rudder(u: Float) = d[20 + (u * 10f).roundToInt()]
    fun tail(index: Int, row: Int, out: Vec3) = point(128 + (index + 2) * 42 + row * 3, out)
    private fun base(side: Float) = if (side < 0f) 32 else 80
    fun leg(side: Float, joint: Int) = point(base(side) + 38 + joint * 3)

    inner class Wing(side: Float) {
        private val i = base(side)
        val fold = d[i]
        val upper = d[i + 1]
        val fore = d[i + 2]
        val hand = d[i + 3]
        val twist = d[i + 4]
        val shoulder = point(i + 5)
        val elbow = point(i + 8)
        val wrist = point(i + 11)
        val finger = point(i + 14)
        fun primaryTip(u: Float, out: Vec3 = Vec3()) = point(i + 17 + (u * 6f).roundToInt() * 3, out)
    }
}
