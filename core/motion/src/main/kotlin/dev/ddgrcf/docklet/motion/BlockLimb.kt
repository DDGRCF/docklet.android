package dev.ddgrcf.docklet.motion

import kotlin.math.*

/** 画布长期持有六条局部骨链。每条链依次存根部、关节、末端及附件角度。 */
internal class RigChain(private val data: FloatArray, private val at: Int) {
    val rootX get() = data[at]
    val rootY get() = data[at + 1]
    val rootZ get() = data[at + 2]
    val midX get() = data[at + 3]
    val midY get() = data[at + 4]
    val midZ get() = data[at + 5]
    val x get() = data[at + 6]
    val y get() = data[at + 7]
    val z get() = data[at + 8]
    fun extra(i: Int) = data[at + 9 + i]
}

internal class Limb {
    val data = FloatArray(132) // 躯干 + 六条骨链 + 方猫尾部五节
    private val legs = arrayOf(RigChain(data, 16), RigChain(data, 32))
    private val arms = arrayOf(RigChain(data, 48), RigChain(data, 64))
    private val ears = arrayOf(RigChain(data, 80), RigChain(data, 96))
    fun leg(side: Int) = legs[if (side < 0) 0 else 1]
    fun arm(side: Int) = arms[if (side < 0) 0 else 1]
    fun ear(side: Int) = ears[if (side < 0) 0 else 1]

    val midX get() = data[0]
    val midY get() = data[1]
    val midZ get() = data[2]
    val x get() = data[3]
    val y get() = data[4]
    val z get() = data[5]

    fun solve(length: Float, dx: Float, dy: Float, dz: Float, outward: Int) {
        data[0] = length; data[1] = dx; data[2] = dy; data[3] = dz; data[4] = outward.toFloat()
        NativeRig.solve(10, data, 6)
    }

    /** 写入 Rust 方块关节解算器的姿态和成长参数。 */
    fun prepare(ch: PixelCharacter, p: StackPose, model: Int) {
        data[0] = model.toFloat(); data[1] = p.animSec; data[2] = p.rest
        data[3] = p.compress; data[4] = p.airborne; data[5] = p.stepLift; data[6] = p.stride
        data[7] = p.pawL; data[8] = p.pawR; data[9] = p.pawIn; data[10] = p.reach
        data[11] = p.balanceX; data[14] = p.earLag
        data[15] = p.earLeft; data[16] = p.earRight
        data[18] = p.excitement; data[19] = p.neck
        data[26] = p.motionScale; data[27] = -1f
        data[28] = ch.form.reach; data[30] = ch.form.maturity
        data[31] = p.gazeX
    }
}

internal fun SculptCanvas.Canvas.turnHead(radians: Float) {
    if (radians == 0f) return
    val cs = cos(radians)
    val sn = sin(radians)
    val a = m00; val b = m10; val d = m20
    m00 = a * cs - m02 * sn; m02 = a * sn + m02 * cs
    m10 = b * cs - m12 * sn; m12 = b * sn + m12 * cs
    m20 = d * cs - m22 * sn; m22 = d * sn + m22 * cs
}
