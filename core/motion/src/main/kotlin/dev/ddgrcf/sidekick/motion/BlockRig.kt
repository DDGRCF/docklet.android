package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas

/** 头壳、面板和附件共用局部坐标，绘制后还原身体的拾取矩阵。 */
internal inline fun Canvas.blockHead(p: StackPose, mobility: Float, nod: Float = 0f, tilt: Float = 0f, draw: () -> Unit) {
    val a = m00; val b = m01; val d = m02
    val e = m10; val f = m11; val g = m12
    val h = m20; val i = m21; val j = m22
    val xScale = sx; val yScale = sy; val zScale = sz
    val headScale = limb.data[11]
    sx *= headScale; sy *= headScale; sz *= headScale
    turnBlockHead(p, mobility, nod, tilt)
    draw()
    sx = xScale; sy = yScale; sz = zScale
    m00 = a; m01 = b; m02 = d
    m10 = e; m11 = f; m12 = g
    m20 = h; m21 = i; m22 = j
}

/** 纯方头的命中表和反投影也使用最终朝向。 */
internal fun Canvas.turnBlockHead(
    p: StackPose, mobility: Float = 0f, nod: Float = 0f, tilt: Float = 0f,
    head: HeadDynamics? = null, growth: Float = 0f,
) {
    val d = headRig.orientation
    d[0] = m00; d[1] = m01; d[2] = m02
    d[3] = m10; d[4] = m11; d[5] = m12
    d[6] = m20; d[7] = m21; d[8] = m22
    d[9] = mobility; d[10] = p.neck; d[11] = p.gazeX; d[12] = nod
    d[13] = p.gazeZ; d[14] = p.reach; d[15] = p.depth; d[16] = p.focus
    d[17] = p.rest; d[18] = tilt
    if (head == null) {
        NativeRig.solve(15, d, 19)
    } else {
        d[19] = head.ordinal.toFloat(); d[20] = p.animSec; d[21] = p.airborne; d[22] = p.compress
        d[23] = p.excitement; d[24] = p.earLag; d[25] = growth
        d[26] = p.earLeft; d[27] = p.earRight; d[28] = p.balanceX; d[29] = p.orbitSec
        NativeRig.solve(18, d)
    }
    m00 = d[0]; m01 = d[1]; m02 = d[2]
    m10 = d[3]; m11 = d[4]; m12 = d[5]
    m20 = d[6]; m21 = d[7]; m22 = d[8]
}

internal fun StackPose.handLift(side: Int) = (if (side < 0) pawL else pawR).coerceIn(0f, 5.2f)

internal inline fun Canvas.blockArm(
    side: Int, width: Float, upper: Int, lower: Int, hand: (Float, Float, Float) -> Unit,
) {
    val arm = limb.arm(side)
    val ex = arm.midX; val ey = arm.midY; val ez = arm.midZ
    val x = arm.x; val y = arm.y; val z = arm.z
    box((arm.rootX + ex) * 0.5f, (arm.rootY + ey) * 0.5f, (arm.rootZ + ez) * 0.5f,
        width, arm.extra(3), width, upper, rotX = arm.extra(4), rotZ = arm.extra(5), edgeHighlight = false)
    box((ex + x) * 0.5f, (ey + y) * 0.5f, (ez + z) * 0.5f,
        width + 0.6f, arm.extra(0), width + 0.6f, lower,
        rotX = arm.extra(1), rotZ = arm.extra(2), edgeHighlight = false)
    anchors.place(this, if (side < 0) "elbowL" else "elbowR", ex, ey, ez)
    anchors.place(this, if (side < 0) "pawL" else "pawR", x, y, z)
    hand(x, y, z)
}

internal inline fun Canvas.blockStep(side: Int, color: Int, boot: (Float, Float, Float) -> Unit) {
    val leg = limb.leg(side)
    val kx = leg.midX; val ky = leg.midY; val kz = leg.midZ
    val x = leg.x; val fy = leg.y; val z = leg.z
    box((kx + x) * 0.5f, (ky + fy) * 0.5f, (kz + z) * 0.5f,
        5.6f, leg.extra(0), 5.6f, color, rotX = leg.extra(1), rotZ = leg.extra(2), edgeHighlight = false)
    anchors.place(this, if (side < 0) "kneeL" else "kneeR", kx, ky, kz)
    anchors.place(this, if (side < 0) "footL" else "footR", x, fy, z)
    boot(x, fy, z)
}
