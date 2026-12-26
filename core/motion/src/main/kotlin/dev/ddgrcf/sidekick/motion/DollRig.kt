package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.FigurineDynamics.*
import kotlin.math.*

/** 两根等长骨段。先限制末端伸展，再把关节放到弯曲平面上。 */
internal class Limb {
    val mesh = LimbMesh()
    var x = 0f; private set
    var y = 0f; private set
    var z = 0f; private set
    var midX = 0f; private set
    var midY = 0f; private set
    var midZ = 0f; private set

    fun solve(length: Float, dx: Float, dy: Float, dz: Float, outward: Int) {
        val d = sqrt(dx * dx + dy * dy + dz * dz)
        val ux = if (d < 0.001f) 0f else dx / d
        val uy = if (d < 0.001f) 1f else dy / d
        val uz = if (d < 0.001f) 0f else dz / d
        val reach = d.coerceIn(length * 0.4f, length * 0.998f)
        x = ux * reach
        y = uy * reach
        z = uz * reach
        // 肘向外、膝向前，投影到垂直于肩腕（或髋踝）连线的平面。
        val poleX = outward.toFloat()
        val poleZ = if (outward == 0) 1f else -0.32f
        val dot = ux * poleX + uz * poleZ
        var bx = poleX - dot * ux
        var by = -dot * uy
        var bz = poleZ - dot * uz
        if (bx*bx + by*by + bz*bz < 0.0001f) {
            bx = -ux * uy
            by = 1f - uy * uy
            bz = -uz * uy
        }
        val bend = 0.5f * sqrt((length * length - reach * reach) / (bx*bx + by*by + bz*bz))
        midX = x * 0.5f + bx * bend
        midY = y * 0.5f + by * bend
        midZ = z * 0.5f + bz * bend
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

internal fun HeadRig.lift(sd: Int) = if (sd == side) pullUp else 0f

/** 天线在根部和灯头之间折叠。灯、光晕、命中点都跟着同一根末节。 */
internal fun SculptCanvas.Canvas.dollAntenna(p: StackPose, side: Int, headY: Float, shaft: Int) {
    val bx = side * 15f
    val by = headY - 32f
    val length = if (side < 0) 29f else 25f
    val light = if (side < 0) SculptCanvas.MINT_ARGB else SculptCanvas.HEART_ARGB
    val swing = p.earLag * 8f + p.resting(1.5f, 0.3f) * sin(p.animSec * 4.5f + side * 0.4f)
    val dx = side * (4f + p.rest * 9f) + swing + headRig.bend(side, p)
    val up = length * 0.95f + headRig.lift(side) * 0.7f - p.rest * 9f - p.compress * 4f
    limb.solve(length, dx, -up, p.balanceY * 6f - p.depth * 12f, side)
    val mx = bx + limb.midX; val my = by + limb.midY
    val x = bx + limb.x; val y = by + limb.y; val z = limb.z
    part = side.toByte()
    line(bx, by, 0f, mx, my, limb.midZ, 2.8f, 2.3f, shaft)
    line(mx, my, limb.midZ, x, y, z, 2.3f, 1.8f, shaft)
    sph(mx, my, limb.midZ, 3.1f, shaft)
    sph(mx, my, limb.midZ + 2f, 1.6f, light, flat = true)
    glowSph(x, y, z, 12f, light, 0.42f)
    sph(x, y, z, 6.5f, light)
    sph(x - 2f, y - 3f, z + 4f, 2.2f, SculptCanvas.WHITE_ARGB, flat = true)
    anchors.place(this, if (side < 0) "earL" else "earR", x, y, z)
    part = 0
}

/** 先定脚底高度，髋随躯干下沉。支撑腿够不到时缩短步幅，屈膝不提脚。 */
internal fun SculptCanvas.Canvas.dollLeg(p: StackPose, side: Int, bob: Float, boot: Int, model: FigurineDynamics) {
    val step = side * p.stride
    val hx = side * 14f
    val hy = 37f + bob
    val lift = max(0f, side * p.stepLift) * 7f + p.airborne * 6f
    val height = 54f - lift - hy
    val limit = sqrt(max(0f, 21.9f * 21.9f - height * height))
    val forward = 4f + step * 11f + p.compress * 6f
    limb.solve(22f, 0f, height, forward.coerceIn(-limit, limit), 0)
    val kneeY = hy + limb.midY
    val x = hx + limb.x; val y = hy + limb.y; val z = limb.z
    if (model == ROBOT) polished {
        line(hx, hy, 0f, hx + limb.midX, kneeY, limb.midZ, 6.1f, 5.7f, boot)
        line(hx + limb.midX, kneeY, limb.midZ, x, y, z, 5.7f, 5.2f, boot)
        bevel.draw(this, x, y + 3.8f, z, 10.2f, 2.9f, 10.7f, boot, bevel = 1.74f)
        bevel.draw(this, x, y, z + 1f, 9.8f, 5.4f, 10f, SculptCanvas.mix(boot, SculptCanvas.SKY_ARGB, 0.36f), bevel = 3f)
        line(x - 5f, y + 1f, z + 11f, x + 5f, y + 1f, z + 11f,
            0.86f, 0.86f, SculptCanvas.MINT_ARGB, flat = true)
    } else hindFoot(model, side, hx, hy, x, y, z, boot)
    anchors.place(this, if (side < 0) "kneeL" else "kneeR", hx + limb.midX, kneeY, limb.midZ)
    anchors.place(this, if (side < 0) "footL" else "footR", x, y, z)
}

internal fun SculptCanvas.Canvas.dollArm(
    ch: PixelCharacter, model: FigurineDynamics, p: StackPose, side: Int, bob: Float, sleeve: Int,
) {
    val robot = model == ROBOT
    val sx = side * 24f; val sy = 18f + bob
    val lift = if (side < 0) p.pawL else p.pawR
    val reach = p.reach.coerceIn(0f, 1f)
    val raised = (lift * 0.25f).coerceIn(0f, 1f)
    val close = (p.pawIn / 2.8f).coerceIn(0f, 1f)
    // 抬爪先绕开胸口，合掌时把掌心送到胸前。侧向摆臂与迈步反相。
    var out = 6f + 5f * raised - 7f * reach
    var down = 15f - lift * 5f
    var forward = 12f - side * p.stride * 9f + 6f * raised + reach * 11f
    when (model) {
        CAT -> {
            // 交替踩奶时，落下的爪子向前按，提起的爪子收在胸前。
            val press = ((p.pawL - p.pawR) * side * 0.5f).coerceIn(-1f, 1f) * minOf(1f, p.pawL, p.pawR)
            out -= raised * 7f
            forward += press * 6f
            down += press * 2.5f
        }
        DOG -> {
            out += reach * 5f
            down -= raised * (2f + ch.style.sociability * 3f)
        }
        TIGER -> {
            out += reach * 7f
            down += 5f * reach
            forward += reach * 6f
        }
        LION -> {
            out += raised * 6f
            down += reach * 7f
            forward -= 5f * raised
        }
        BUNNY -> out -= 9f * max(raised, p.airborne) + p.compress * 5f
        ROBOT -> forward += 5f * reach
        else -> Unit
    }
    out += (-16f - out) * close
    forward += (22f - forward) * close
    limb.solve(if (robot) 29f else 26f, side * out, down, forward, side)
    val ex = sx + limb.midX; val ey = sy + limb.midY; val ez = 4f + limb.midZ
    val x = sx + limb.x; val y = sy + limb.y; val z = 4f + limb.z
    if (robot) polished {
        val seam = SculptCanvas.mix(sleeve, SculptCanvas.MINT_ARGB, 0.35f)
        line(sx, sy, 4f, ex, ey, ez, 5.8f, 3.72f, sleeve)
        solidOval(ex, ey, ez, 6.1f, 6.1f, 5.24f, seam)
        sph(ex, ey, ez + 4f, 2.7f, SculptCanvas.MINT_ARGB, flat = true)
        line(ex, ey, ez, x, y, z, 3.6f, 4.3f, sleeve)
        line(ex + side * 2f, ey, ez + 3f, x + side * 3f, y, z + 3f, 1.12f, 1.1f, ch.paletteArgb[2])
        bevel.draw(this, x, y, z, 7.3f, 7.64f, 6.9f, sleeve, bevel = 4.2f)
        relief(Relief.COIL, x, y, z + 6.56f, 4.2f, 4.2f, 1.7f, ch.paletteArgb[2], SculptCanvas.MINT_ARGB)
    } else satin {
        val coat = when (model) {
            BUNNY -> SculptCanvas.mix(SculptCanvas.WHITE_ARGB, ch.paletteArgb[2], 0.16f)
            FOX -> ch.paletteArgb[1]
            else -> sleeve
        }
        forePaw(model, side, raised, sx, sy, ex, ey, ez, x, y, z, coat, ch.pawArgb, ch.paletteArgb[8])
    }
    anchors.place(this, if (side < 0) "elbowL" else "elbowR", ex, ey, ez)
    anchors.place(this, if (side < 0) "pawL" else "pawR", x, y, z)
}
