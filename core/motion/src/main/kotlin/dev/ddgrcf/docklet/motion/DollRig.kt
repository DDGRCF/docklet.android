package dev.ddgrcf.docklet.motion

import dev.ddgrcf.docklet.motion.FigurineDynamics.*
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
    val mesh = LimbMesh()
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

    /** 对应 body_rig::Pose。前 33 个值为共享输入，余下参数按体型补充。 */
    fun prepare(ch: PixelCharacter, p: StackPose, model: Int, drag: HeadRig) {
        data[0] = model.toFloat(); data[1] = p.animSec; data[2] = p.rest
        data[3] = p.compress; data[4] = p.airborne; data[5] = p.stepLift; data[6] = p.stride
        data[7] = p.pawL; data[8] = p.pawR; data[9] = p.pawIn; data[10] = p.reach
        data[11] = p.balanceX; data[12] = p.balanceY; data[13] = p.depth; data[14] = p.earLag
        data[15] = p.earLeft; data[16] = p.earRight; data[17] = p.focus
        data[18] = p.excitement; data[19] = p.neck
        data[20] = ch.style.energy; data[21] = ch.style.curiosity; data[22] = ch.style.sociability
        data[23] = drag.side.toFloat(); data[24] = drag.pullX; data[25] = drag.pullUp
        data[26] = p.motionScale; data[27] = -1f
        data[28] = ch.form.reach; data[29] = ch.form.strength; data[30] = ch.form.maturity
        data[31] = p.gazeX; data[32] = ch.form.softness
        // 33–47 留给四足姿态。Rust 读取发射标记后会用肩部坐标覆盖这个位置。
        data[48] = if (p.clip == "antenna_signal") 1f else 0f
    }
}

/** 颈部、耳朵、装饰和拾取锚点共用同一局部坐标系。 */
internal inline fun SculptCanvas.Canvas.at(
    x: Float, y: Float, z: Float, yaw: Float, scale: Float, pitch: Float = 0f,
    draw: SculptCanvas.Canvas.() -> Unit,
) {
    val oldX = ox; val oldY = oy; val oldZ = oz
    val a = sx; val b = sy; val d = sz
    val upX = m01; val upY = m11; val upZ = m21
    val r0 = m00; val r1 = m02; val r2 = m10; val r3 = m12; val r4 = m20; val r5 = m22
    ox = pxOf(x, y, z); oy = pyOf(x, y, z); oz = pzOf(x, y, z)
    sx *= scale; sy *= scale; sz *= scale
    turnHead(yaw)
    if (pitch != 0f) {
        val cs = cos(pitch)
        val sn = sin(pitch)
        m01 = upX * cs + m02 * sn; m02 = m02 * cs - upX * sn
        m11 = upY * cs + m12 * sn; m12 = m12 * cs - upY * sn
        m21 = upZ * cs + m22 * sn; m22 = m22 * cs - upZ * sn
    }
    draw()
    m01 = upX; m11 = upY; m21 = upZ
    ox = oldX; oy = oldY; oz = oldZ
    sx = a; sy = b; sz = d
    m00 = r0; m02 = r1; m10 = r2; m12 = r3; m20 = r4; m22 = r5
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

internal fun HeadRig.lift(sd: Int) = if (sd == side) pullUp else 0f

/** 天线在根部和灯头之间折叠。灯、光晕、命中点都跟着同一根末节。 */
internal fun SculptCanvas.Canvas.dollAntenna(side: Int, shaft: Int) {
    val ear = limb.ear(side)
    val bx = ear.rootX; val by = ear.rootY; val bz = ear.rootZ
    val light = if (side < 0) SculptCanvas.MINT_ARGB else SculptCanvas.HEART_ARGB
    val mx = ear.midX; val my = ear.midY
    val x = ear.x; val y = ear.y; val z = ear.z
    part = side.toByte()
    // 固定套座咬合外壳，中段弯折时露出内侧指示灯。
    solidOval(bx, by, bz, 5.1f, 4.4f, 5.4f, shaft)
    solidOval(bx, by - 2.7f, bz, 3.9f, 2.1f, 4.2f, SculptCanvas.mix(shaft, light, 0.66f))
    line(bx, by, bz, mx, my, ear.midZ, 2.8f, 2.3f, shaft)
    line(mx, my, ear.midZ, x, y, z, 2.3f, 1.8f, shaft)
    sph(mx, my, ear.midZ, 3.1f, shaft)
    sph(mx, my, ear.midZ + 2f, 1.6f, light, flat = true)
    glowSph(x, y, z, 12f, light, 0.42f)
    sph(x, y, z, 6.5f, light)
    sph(x - 2f, y - 3f, z + 4f, 2.2f, SculptCanvas.WHITE_ARGB, flat = true)
    anchors.place(this, if (side < 0) "earL" else "earR", x, y, z)
    part = 0
}

/** 先定脚底高度，髋随躯干下沉。支撑腿够不到时缩短步幅，屈膝不提脚。 */
internal fun SculptCanvas.Canvas.dollLeg(side: Int, ch: PixelCharacter, model: FigurineDynamics) {
    val leg = limb.leg(side)
    val hx = leg.rootX; val hy = leg.rootY
    val kneeY = leg.midY
    val x = leg.x; val y = leg.y; val z = leg.z
    if (model == ROBOT) polished {
        val boot = ch.paletteArgb[6]
        val shell = SculptCanvas.mix(boot, SculptCanvas.SKY_ARGB, 0.36f)
        line(hx, hy, leg.rootZ, leg.midX, kneeY, leg.midZ, 7f, 5.7f, boot)
        line(leg.midX, kneeY, leg.midZ, x, y, z, 5.7f, 6.4f, boot)
        bevel.draw(this, leg.midX, kneeY, leg.midZ, 7.1f, 4.3f, 6.5f, shell, bevel = 2.7f)
        bevel.draw(this, x, y + 3.8f, z, 10.2f, 2.9f, 10.7f, boot, bevel = 1.74f)
        bevel.draw(this, x, y, z + 1f, 9.8f, 5.4f, 10f, shell, bevel = 3f)
        line(x - 5f, y + 1f, z + 11f, x + 5f, y + 1f, z + 11f,
            0.86f, 0.86f, SculptCanvas.MINT_ARGB, flat = true)
    } else hindFoot(model, side, leg, ch)
    anchors.place(this, if (side < 0) "kneeL" else "kneeR", leg.midX, kneeY, leg.midZ)
    anchors.place(this, if (side < 0) "footL" else "footR", x, y, z)
}

internal fun SculptCanvas.Canvas.dollArm(ch: PixelCharacter, model: FigurineDynamics, side: Int, sleeve: Int) {
    val arm = limb.arm(side)
    val sx = arm.rootX; val sy = arm.rootY
    val ex = arm.midX; val ey = arm.midY; val ez = arm.midZ
    val x = arm.x; val y = arm.y; val z = arm.z
    if (model == ROBOT) polished {
        val seam = SculptCanvas.mix(sleeve, SculptCanvas.MINT_ARGB, 0.35f)
        line(sx, sy, arm.rootZ, ex, ey, ez, 5.8f, 3.72f, sleeve)
        solidOval(ex, ey, ez, 6.1f, 6.1f, 5.24f, seam)
        sph(ex, ey, ez + 4f, 2.7f, SculptCanvas.MINT_ARGB, flat = true)
        line(ex, ey, ez, x, y, z, 3.6f, 4.3f, sleeve)
        line(ex + side * 2f, ey, ez + 3f, x + side * 3f, y, z + 3f, 1.12f, 1.1f, ch.paletteArgb[2])
        at(x, y, z, arm.extra(2), 1f, arm.extra(1)) {
            bevel.draw(this, 0f, 0f, 0f, 7.3f, 7.64f, 6.9f, sleeve, bevel = 4.2f)
            relief(Relief.COIL, 0f, 0f, 6.56f, 4.2f, 4.2f, 1.7f, ch.paletteArgb[2], SculptCanvas.MINT_ARGB)
        }
    } else satin {
        val coat = when (model) {
            BUNNY -> SculptCanvas.mix(SculptCanvas.WHITE_ARGB, ch.paletteArgb[2], 0.16f)
            FOX -> ch.paletteArgb[1]
            else -> sleeve
        }
        forePaw(model, side, arm, coat, ch.pawArgb, ch.paletteArgb[8])
    }
    anchors.place(this, if (side < 0) "elbowL" else "elbowR", ex, ey, ez)
    anchors.place(this, if (side < 0) "pawL" else "pawR", x, y, z)
}
