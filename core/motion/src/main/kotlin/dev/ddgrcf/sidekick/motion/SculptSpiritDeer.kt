package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Basis3
import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.CREAM_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SKY_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import dev.ddgrcf.sidekick.motion.SculptCanvas.shade
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** 以蹄底为支撑点。躯干从尾根到颈顶共用一张网格，头、角和耳共用头骨坐标。 */
internal class SculptSpiritDeer(private val c: Canvas, ch: PixelCharacter, private val pose: StackPose) {
    private val white = ch.paletteArgb[9]
    private val coat = ch.paletteArgb[1]
    private val blue = ch.paletteArgb[4]
    private val hoof = ch.paletteArgb[8]
    private val ink = ch.paletteArgb[10]
    private val gold = ch.paletteArgb[5]
    private val dusk = mix(blue, hoof, 0.45f)
    private val frost = mix(blue, coat, 0.45f)
    private val velvet = mix(dusk, blue, 0.41f)
    private val honey = mix(gold, 0xFF9E4B25.toInt(), 0.46f)
    private val form = ch.form
    private val t = pose.animSec
    private val pace = hypot(pose.stride, pose.stepLift).coerceAtMost(1f)
    private val phase = kotlin.math.atan2(pose.stride, pose.stepLift)
    private val jump = pose.airborne
    private val action = pose.scene?.action
    private val feeding = pose.feeding.coerceIn(0f, 1f)
    private val seconds = if (feeding > 0f) pose.elapsedSec else pose.scene?.seconds ?: 0f
    private val support = (1f - maxOf(jump, pace, pose.rest)).coerceIn(0f, 1f)
    private val amount = (pose.scene?.intensity ?: 0f).coerceIn(0f, 1f)
    // 雕塑沿 +X 站立。转头只参考主动朝向，保留手机和观察者手动转动的角度。
    private val facing = pose.scene?.facing ?: (PI.toFloat() * 0.5f)
    private val turning = (pose.scene?.turning ?: 0f) * support
    private val lag = (pose.scene?.turnLag ?: 0f) * (1f - pose.rest)
    private val pivot = DeerPivot(pose.scene?.turnTravel ?: 0f, turning)
    private val sideView = sin(facing)
    private fun rearView(angle: Float) = ((-cos(angle) - 0.2f) / 0.68f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    private val rear = rearView(facing)
    // 转到后侧时自然抬头，从肩上回望。低头时只让一条前腿刨地。
    private val grounded = support * (1f - rear) * (1f - turning * turning * (3f - 2f * abs(turning)))
    private val graze = grounded * if (action == SceneAction.GRAZE) maxOf(amount, feeding) else feeding
    private val forage = if (action == SceneAction.FORAGE) grounded * amount * (1f - feeding) else 0f
    private val lookout = support * amount * (1f - feeding) * when (action) {
        SceneAction.LOOKOUT -> 1f
        SceneAction.GRAZE, SceneAction.FORAGE -> rear
        else -> 0f
    }
    private val glance = rear * facing.coerceIn(-1f, 1f) * (0.57f + 0.43f * sin(seconds * 1.52f - 0.9f))
    private val scan = sin(seconds * 2.8f)
    private val chew = graze * (0.5f - 0.5f * cos(seconds * 9.4f))
    private val pawPhase = ((t % 7.3f - 2.6f) / 0.95f).coerceIn(0f, 1f)
    private val brushTime = (seconds % 2.8f - 0.85f).coerceIn(0f, 1f)
    private val paw = (sin(pawPhase * PI.toFloat()).let { it * it * (1f - pace) * pose.idleWeight } *
        (1f - graze - forage - lookout) + sin(brushTime * PI.toFloat()) * forage * 0.62f) * (1f - pivot.weight)
    private val recoil = maxOf(0f, -pose.depth)
    private val reach = maxOf(pose.reach, pose.depth) * (1f - graze)
    private val sway = 3.5f * pose.balanceX - 3f * paw + sin(t * 1.65f) * 0.9f + 4f * pose.depth + 2f * graze + forage
    private val rise = 5f * pose.compress + 3f * pose.rest + 3f * recoil - 9f * jump + 2f * pace * cos(phase * 2f) + 1.2f * graze
    private val slope = pose.balanceY * 0.065f + paw * 0.052f - jump * 0.09f + pace * sin(phase * 2f) * 0.05f + 0.06f * graze
    private fun spine(x: Float) = rise + x * slope
    private val naturalNod = pose.focus * 6f + pose.rest * 26f + paw * 5f + pose.balanceY * 3f + 5f * reach - 3f * recoil -
        pose.gazeZ * 2f + sin(t * 2.15f) * 1.3f + pace * sin(phase * 2f - 0.8f) * 2f
    // 从肩到头骨的向量是 (20, -40)。绕肩转动时保持颈长，头骨另有俯角和左右转动。
    private val bend = 1.79f * graze + (1.26f + 0.09f * scan) * forage - 0.14f * lookout
    private val nod = naturalNod * (1f - graze) + 20f * sin(bend) + 40f * (1f - cos(bend)) - chew * 1.9f
    private val neckTurn = 0.31f * sideView + 1.08f * glance * lookout - 0.26f * turning
    // 先绕肩俯仰，再让整个颈部向侧方转动，避免低头回望时颈部忽长忽短。
    private val neckSpan = 20f * cos(bend) + 40f * sin(bend)
    private val extension = 0.47f * naturalNod * (1f - graze) + 4f * reach - 6f * recoil +
        neckSpan * cos(neckTurn) - 20f
    private val head = run {
        val weight = graze + forage + lookout
        val atRest = (0.75f - 0.1f * pose.rest) * sideView + sin(t * 1.45f) * 0.065f
        val turn = atRest * (1f - weight) + (0.33f * sideView + scan * 0.09f) * graze +
            (0.35f * sideView + scan * 0.23f) * forage +
            (1.05f * sideView * (1f - rear) + 1.77f * glance + scan * 0.13f) * lookout -
            0.11f * pose.gazeX - 0.42f * turning
        val pitch = (0.022f * naturalNod - 0.14f * jump) * (1f - weight) +
            0.81f * graze + (0.57f + 0.06f * scan) * forage - 0.15f * lookout
        Basis3.fromForward(
            Vec3(39f + sway + extension, -32f + spine(35f) + nod,
                pivot.lateral(24f) + neckSpan * sin(neckTurn) + pose.neck * 8f + pose.depth * 7f +
                    scan * (3f * graze + 8f * forage)),
            Vec3(cos(pitch) * cos(turn), sin(pitch), cos(pitch) * sin(turn)),
            bankRad = pose.balanceX * 0.14f + 0.04f * sin(t * 1.86f) + 0.13f * lookout * scan,
        )
    }
    private val collarAngle = bend * 0.81f
    private val collarX = 32f + sway + extension * 0.45f
    private val collarY = -12f + spine(32f) + nod * 0.45f

    private fun trunkZ(x: Float, u: Float) = pivot.lateral(x) * (1f - u) + head.oz * u
    private val collarZ = trunkZ(32f, 0.45f)

    private companion object {
        const val FLOOR = 73f
        const val SIDES = 16
        val radial = FloatArray(SIDES) { cos(it * 2.0 * PI / SIDES).toFloat() }
        val lateral = FloatArray(SIDES) { sin(it * 2.0 * PI / SIDES).toFloat() }
    }

    // 重用相邻两圈的顶点。截面从脊背转向颈背时，腹侧的轴也逐渐转向胸前。
    private var prev = Array(SIDES) { Vec3() }
    private var next = Array(SIDES) { Vec3() }
    private val colors = IntArray(SIDES)
    private var fresh = true
    // 光线转到模型坐标。每个截面算两条轴的光照，再沿环插值，换角度时胸腹两侧自然明暗交替。
    private val lightX = -0.40f * c.m00 - 0.54f * c.m10 + 0.74f * c.m20
    private val lightY = -0.40f * c.m01 - 0.54f * c.m11 + 0.74f * c.m21
    private val lightZ = -0.40f * c.m02 - 0.54f * c.m12 + 0.74f * c.m22

    private fun section(
        x: Float, y: Float, z: Float, dx: Float, dy: Float, width: Float,
        back: Int, flank: Int, front: Int, local: Basis3? = null, crossX: Float = 0f,
    ) {
        for (i in 0 until SIDES) {
            val a = x + dx * radial[i] + crossX * lateral[i]
            val b = y + dy * radial[i]
            val d = z + width * lateral[i]
            if (local == null) next[i].set(a, b, d)
            else next[i].set(local.wx(a, b, d), local.wy(a, b, d), local.wz(a, b, d))
        }
        val lx = if (local == null) lightX else lightX * local.fx + lightY * local.fy + lightZ * local.fz
        val ly = if (local == null) lightY else lightX * local.dx + lightY * local.dy + lightZ * local.dz
        val lz = if (local == null) lightZ else lightX * local.rx + lightY * local.ry + lightZ * local.rz
        val across = (crossX * lx + width * lz) / hypot(crossX, width).coerceAtLeast(0.01f)
        val up = (dx * lx + dy * ly) / hypot(dx, dy).coerceAtLeast(0.01f)
        fun lit(i: Int): Int {
            val color = mix(flank, if (radial[i] > 0f) back else front, abs(radial[i]))
            return shade(color, 0.89f + 0.15f * (up * radial[i] + across * lateral[i]))
        }
        var last = lit(SIDES - 1)
        var lastBase = colors[SIDES - 1]
        for (i in 0 until SIDES) {
            val color = lit(i)
            if (!fresh) {
                val j = if (i == 0) SIDES - 1 else i - 1
                val a = prev[j]
                val b = prev[i]
                val d = next[i]
                val e = next[j]
                c.quad(a.x, a.y, a.z, lastBase, b.x, b.y, b.z, colors[i],
                    d.x, d.y, d.z, color, e.x, e.y, e.z, last, flat = true)
            }
            lastBase = colors[i]
            colors[i] = color
            last = color
        }
        val swap = prev
        prev = next
        next = swap
        fresh = false
    }

    fun draw() {
        val breath = sin(t * 2.15f) * 0.9f
        var row = 0
        fun trunk(x: Float, y: Float, dx: Float, dy: Float, w: Float, mid: Int, u: Float = 0f) {
            // 截面随颈部转动，低头时保留喉部厚度。
            val angle = if (u == 0f) 0f else bend * (0.36f + 0.64f * sqrt(u))
            val a = dx * (1f - pose.rest * u * 0.85f)
            val b = dy - pose.rest * u * 6f
            section(x + sway + u * extension, y + spine(x) + u * nod, trunkZ(x, u),
                a * cos(angle) - b * sin(angle), a * sin(angle) + b * cos(angle),
                w, if (u == 0f) dusk else blue, mid, white)
            row++
            if (row in 3..13) pelage(row, u > 0f)
        }
        trunk(-50f, 9f, 0f, 0f, 0f, coat)
        trunk(-47f, 8f, 0f, -10f, 9f, frost)
        trunk(-40f, 8f, 0f, -16f, 14f, blue)
        trunk(-31f, 8f, 0f, -19f, 17f, blue)
        trunk(-23f, 7f, 0f, -17f, 16f, blue)
        trunk(-12f, 7f, 0f, -15f, 13.5f, blue)
        trunk(-2f, 9f, 0f, -16f, 14f, frost)
        trunk(10f, 9f, 0f, -19f - breath, 17f, frost)
        trunk(19f, 8f, -3f, -20f - breath, 18f, coat)
        trunk(26f, 5f, -9f, -18f + 2f * pose.rest, 16f, coat, 0.1f)
        trunk(30f, -2f, -13f, -10f - 2f * pose.rest, 13f, coat, 0.25f)
        trunk(32f, -12f, -11f, -4f - 3f * pose.rest, 10f, frost, 0.45f)
        trunk(33f, -21f, -9f, -3f, 9f, coat, 0.74f)
        trunk(38f, -31f, -9f, -3f, 9f, coat, 1f)
        trunk(39f, -32f, 0f, 0f, 0f, coat, 1f)
        tail()
        for (side in -1..1 step 2) {
            markings(side)
            leg(side, false)
            leg(side, true)
        }
        c.polished { collar() }
        c.anchors.place(c, "body", sway, spine(0f), pivot.lateral(0f))
        c.anchors.place(c, "feet", 0f, FLOOR - jump * 18f, 0f)
        face()
    }

    /** 沿网格从肩胛向腰臀铺毛。颈侧由耳后朝肩头收束，喉下毛领向胸骨加长。 */
    private fun pelage(row: Int, neck: Boolean) {
        // section 已交换顶点行，prev 为新圈，next 为前一圈。
        for (j in prev.indices) {
            if (!neck && radial[j] < -0.67f) continue
            val a = prev[j]
            val b = next[j]
            val side = lateral[j]
            val light = radial[j]
            val chest = neck && light < -0.2f
            val dx = a.x - b.x
            val dy = a.y - b.y
            val dz = a.z - b.z
            val nx = light * dy
            val ny = -light * dx
            val nz = side * sqrt(dx * dx + dy * dy)
            if (nx * c.m20 + ny * c.m21 + nz * c.m22 < -3.5f) continue
            val seed = row * SIDES + j
            val length = when {
                chest -> 1.15f + form.softness * 0.33f
                neck -> 0.93f
                else -> 0.89f
            } + 0.14f * sin(seed * 3.62f)
            val tint = if (chest) frost else mix(frost, velvet, 0.43f + light * 0.65f)
            val end = if (chest) white else mix(frost, blue, 0.46f + 0.38f * light)
            val tuft = if (chest) 3.14f else 2.75f
            c.furLock(a.x, a.y, a.z,
                a.x - dx * length, a.y - dy * length + if (neck) 0f else 1.8f,
                a.z - dz * length + 0.85f * side, nx, ny, nz, tuft, tint, end, seed)
        }
    }

    private fun tail() {
        val wag = 4f * sin(t * 3f) + 5f * jump - 11f * pose.rest
        val turn = sin(t * 3f - 0.65f) * 7f - pose.balanceX * 3f - 21f * lag
        val y = spine(-44f)
        fresh = true
        for (k in 0..8) {
            val u = k / 8f
            val r = (1f - u) * (4f + 7f * sin(u * PI.toFloat()))
            section(-43f + sway - 20f * u, y + 4f - (4f + wag) * u - 12f * u * u,
                pivot.lateral(-43f) + turn * u, r * 0.7f, -r, 0.9f * r, dusk, mix(blue, white, u), white)
        }
    }

    private fun markings(side: Int) {
        // 梅花斑沿背线排成错开的两行，毛尖从肩向腰后掠。
        for (i in 0..7) {
            val x = -39f + 6.6f * i
            val z = when (i) { 0 -> 14f; 1, 2 -> 17f; 3 -> 15.5f; 4, 5 -> 14f; else -> 16.5f }
            val y = spine(x) + (if (i % 2 == 0) 1.5f else 6f) + sin(i * 2.4f) * 1.6f
            val r = if (i % 3 == 1) 2.2f else 1.55f
            val center = pivot.lateral(x)
            c.line(x + sway, y, center + (z - 1f) * side, x + sway - 2f, y + 0.65f, center + z * side,
                r, 0.48f, white, flat = true)
            if (i % 2 == 1) c.sph(x + sway + 1f, y - 7f, center + (z - 2f) * side, 1.1f, CREAM_ARGB, flat = true)
        }
        val z = collarZ
        val cs = cos(collarAngle)
        val sn = sin(collarAngle)
        for (i in 0..4) {
            val r = i % 2
            val root = -8f + 4f * i
            val end = -14f + 5f * i
            val length = 16f + i + 3f * r
            c.furLock(collarX + root * cs - 5f * sn, collarY + root * sn + 5f * cs, z + side * 9f,
                collarX + end * cs - length * sn, collarY + end * sn + length * cs,
                z + side * (16f - i), 0.35f * cs, 0.35f * sn, side.toFloat(),
                3.5f, if (i == 0) velvet else blue, if (r == 0) coat else white, i + 19)
        }
    }

    private fun collar() {
        val x = collarX
        val y = collarY
        val z = collarZ
        val a = 12f - 8f * pose.rest
        val b = 4f + 6f * pose.rest
        val dx = a * cos(collarAngle) - b * sin(collarAngle)
        val dy = a * sin(collarAngle) + b * cos(collarAngle)
        // 沿颈部椭圆截面一周，坠铃随冲量滞后。
        for (i in 0 until SIDES) {
            val j = (i + 1) % SIDES
            c.line(x + dx * radial[i], y + dy * radial[i], z + 11.5f * lateral[i],
                x + dx * radial[j], y + dy * radial[j], z + 11.5f * lateral[j],
                2.45f, 2.45f, mix(dusk, ink, 0.48f), flat = true)
            c.line(x + dx * radial[i], y + dy * radial[i], z + 12.6f * lateral[i],
                x + dx * radial[j], y + dy * radial[j], z + 12.6f * lateral[j],
                1.45f, 1.45f, if (i % 4 == 0) gold else SKY_ARGB)
            if (i % 4 == 0) c.sph(x + dx * radial[i], y + dy * radial[i],
                z + 12.6f * lateral[i], 2f, gold)
        }
        val bx = x + dx + 0.8f + 1.8f * sin(t * 2.9f) - 2f * pose.earLag
        val by = y + dy + 5.4f
        val bz = z + 7f * lag
        c.line(x + dx, y + dy, z, bx, by, bz, 1.25f, 1.25f, gold)
        c.solidOval(bx, by, bz, 4f, 4.5f, 4f, gold)
        c.solidOval(bx, by + 0.3f, bz, 4.6f, 0.72f, 4.6f, CREAM_ARGB)
        c.relief(Relief.LOTUS, bx + 1.9f, by, bz, 5.9f, 6.1f, 2.68f, gold, SKY_ARGB, side = 1)
        c.sph(bx - 1f, by - 1f, bz + 3.2f, 1.1f, white, flat = true)
        c.line(bx, by + 1.3f, bz + 3.6f, bx, by + 3.5f, bz + 2f, 0.9f, 0.4f, ink, flat = true)
    }

    private fun leg(side: Int, front: Boolean) {
        val sign = if (front) 1 else -1
        val diagonal = sign * side
        val brush = if (front && side == 1) paw else 0f
        val swing = diagonal * pose.stride
        val flex = maxOf(0f, diagonal * pose.stepLift, pivot.lift(diagonal) * 0.54f)
        val hip = if (front) 24f else -32f
        val shoulderZ = side * 10f + pivot.lateral(hip)
        // 按落蹄时的方向决定站距。转身时前腿分开，给另一只蹄留出迈步的空间。
        val offset = pivot.contactYaw(diagonal)
        val contact = facing + offset
        val sideAtPlant = sin(contact)
        val rearStep = rearView(contact) * ((abs(sideAtPlant) - 0.08f) / 0.14f).coerceIn(0f, 1f)
        val width = (if (front) 6.5f + 5.5f * pivot.weight else 16.5f) + sign * 2.6f * rearStep
        val legReach = reach * (1f - pivot.weight)
        val pawTime = pawPhase + (brushTime - pawPhase) * forage
        val stagger = side * (9.5f - 6f * pace) * sideAtPlant * sideAtPlant * sideAtPlant
        val strideX = hip + 2f - stagger + swing * 21f + brush * (pawTime - 0.45f) * 38f +
            jump * (if (front) -6f else -15f) + (if (front) 9f * legReach else -4f * recoil)
        val cs = cos(offset)
        val sn = sin(offset)
        val footX = strideX * cs + side * width * sn
        val z = side * width * cs - strideX * sn
        val curl = maxOf(flex, brush, jump, if (front && side > 0) legReach else 0f)
        val footY = FLOOR - maxOf(flex * 17f, brush * 16f, jump * (if (front) 27f else 18f),
            if (front && side > 0) legReach * 10f else 0f)
        val fetlockX = footX - 4f + 5f * curl
        val fetlockY = footY - 10f
        val step = -0.68f * stagger
        val jointX = hip + sway + step + swing * 8f - sign * (if (front) 5f else 10f)
        val jointY = spine(hip) + 24f - flex * 6f - jump * 5f
        // 肘到球节之间用等长双连杆，前腕向前收，后飞节向后收。
        val dx = fetlockX - jointX
        val dy = fetlockY - jointY
        val span = hypot(dx, dy)
        val length = if (front) 41f else 46f
        val dz = z - shoulderZ
        val bend = sign * 0.5f * sqrt(maxOf(0f, length * length - span * span - dz * dz)) / span.coerceAtLeast(1f)
        val kneeX = jointX + dx * 0.5f + dy * bend
        val kneeY = jointY + dy * 0.5f - dx * bend
        fun ring(x: Float, y: Float, r: Float, w: Float, col: Int, tilt: Float = 0f) {
            val far = maxOf(-side * c.m22, -sign * c.m20).coerceAtLeast(0f)
            val base = mix(col, hoof, 0.36f * far)
            val lateral = shoulderZ + dz * ((y - jointY) / dy.coerceAtLeast(1f)).coerceIn(0f, 1f)
            section(x, y, lateral, -r, tilt, w, shade(base, 0.68f), base, shade(base, 1.14f))
        }
        fresh = true
        val shoulder = hip + sway + step * 0.46f
        val shoulderY = spine(hip) + 12f
        ring(shoulder, shoulderY - 9f, 3f, 2f, frost)
        ring(shoulder, shoulderY, if (front) 9f else 13f, 7f, frost)
        ring(shoulder * 0.35f + jointX * 0.65f, shoulderY * 0.35f + jointY * 0.65f,
            if (front) 7.4f else 10f, 6.5f, coat)
        ring(jointX, jointY, if (front) 5.8f else 7.3f, 5.5f, coat)
        ring(jointX * 0.65f + kneeX * 0.35f, jointY * 0.65f + kneeY * 0.35f,
            4.35f, 4.35f, frost, (kneeX - jointX) * 0.17f)
        ring(jointX * 0.15f + kneeX * 0.85f, jointY * 0.15f + kneeY * 0.85f,
            3.35f, 3.35f, frost, (kneeX - jointX) * 0.12f)
        ring(kneeX, kneeY, 3.85f, 3.5f, blue)
        ring(kneeX * 0.85f + fetlockX * 0.15f, kneeY * 0.85f + fetlockY * 0.15f,
            3f, 3f, frost, (fetlockX - kneeX) * 0.12f)
        ring(kneeX * 0.55f + fetlockX * 0.45f, kneeY * 0.55f + fetlockY * 0.45f,
            2.55f, 2.6f, coat, (fetlockX - kneeX) * 0.12f)
        ring(fetlockX, fetlockY - 2f, 2.35f, 2.45f, blue)
        ring(fetlockX, fetlockY, 3.2f, 3.3f, dusk)
        ring(fetlockX + 0.6f, fetlockY + 2f, 3f, 3.2f, SKY_ARGB)
        ring(footX - 1.8f, footY - 6f, 3.4f, 3.4f, hoof, -curl)
        ring(footX - 1f, footY - 3f - curl, 4.4f, 3.7f, hoof, -2.8f * curl)
        ring(footX, footY - 3f * curl, 4.8f, 3.7f, ink, -3f * curl)
        ring(footX, footY - 3f * curl, 0f, 0f, ink)
        c.line(footX + 0.6f, footY - 4.8f, z + 3.2f * side,
            footX + 2.5f, footY - 1f - curl, z + 3.5f * side, 0.28f, 0.7f, ink, flat = true)
        val foot = if (front) {
            if (side > 0) "pawR" else "pawL"
        } else {
            if (side > 0) "footR" else "footL"
        }
        c.anchors.place(c, foot, footX, footY, z)
    }

    private fun face() {
        fun skull(x: Float, y: Float, r: Float, w: Float, color: Int) {
            section(x, y, 0f, 0f, -r, w, blue, color, white, head)
        }
        fresh = true
        skull(-14f, 0f, 0f, 0f, frost)
        skull(-11f, -1f, 9f, 8f, frost)
        skull(-6f, 0f, 13f, 12f, coat)
        skull(2f, 0f, 14f, 13f, coat)
        skull(9f, 1f, 12f, 12f, coat)
        skull(15f, 4f, 8f, 8.8f, frost)
        skull(21f, 7f, 5.2f, 6.4f, white)
        skull(26f, 7f, 4.6f, 5.4f, white)
        skull(28f, 7f, 0f, 0f, coat)
        c.polished { solidOval(27f, 5.2f, 0f, 3.4f, 3f, 5.6f, ink, head) }
        for (s in -1..1 step 2) {
            c.solidOval(28.9f, 5.2f, s * 3.1f, 1f, 1.3f, 1.63f, 0xFF111B35.toInt(), head, flat = true)
            c.localLine(head, 27.9f, 3.1f, 3.4f * s, 28.9f, 3f, 1.4f * s, 0.52f, 0.38f, frost)
        }
        c.localLine(head, 12f, -8.9f, 0f, 16.2f, -3.2f, 0f, 1.9f, 0.39f, white, CREAM_ARGB)
        for (j in 0..4) {
            val x = 1f + j * 2.1f
            c.furLock(head.wx(x, -13f, 0f), head.wy(x, -13f, 0f), head.wz(x, -13f, 0f),
                head.wx(x - 9f, -17f, 0f), head.wy(x - 9f, -17f, 0f), head.wz(x - 9f, -17f, 0f),
                -head.dx, -head.dy, -head.dz, 5.2f - j * 0.8f, blue, if (j % 2 == 0) white else frost, j)
        }
        fun anchor(name: String, x: Float, y: Float, z: Float) {
            c.anchors.place(c, name, head.wx(x, y, z), head.wy(x, y, z), head.wz(x, y, z))
        }
        // 下颌轻轻侧磨，嘴部锚点随咬合线移动。
        val jaw = chew * 1.6f
        val grind = sin(seconds * 9.4f) * graze * 1.2f
        if (graze > 0f) {
            c.localLine(head, 15f, 8f, 0f, 24f, 8f + jaw, grind, 4.8f, 4.1f, frost, white)
        }
        anchor("mouth", 27f, 9f + jaw, grind)
        anchor("head", 0f, -18f, 0f)
        for (s in -1..1 step 2) {
            val eye = 10.7f * s
            anchor(if (s > 0) "eyeL" else "eyeR", 8f, -1f, eye)
            c.localLine(head, 2f, -7f, 11.4f * s, 10f, -6f, 10.5f * s, 1.25f, 0.5f, white, frost)
            c.localLine(head, 3f, 4f, 12.3f * s, 11f, 4.8f, 10.8f * s, 1.4f, 0.6f, white, CREAM_ARGB)
            c.localSph(head, 0f, 2f, 13f * s, 0.85f, white, flat = true)
            c.localLine(head, 19f, 8.8f, 6.1f * s, 26f, 9.6f + jaw, 4.5f * s + grind, 0.5f, 0.8f, dusk, ink)
            if (pose.blink || pose.rest > 0.8f) {
                c.localLine(head, 2f, -1f, 13f * s, 8f, 1f, 12.4f * s, 0.65f, 1.3f, ink)
                c.localLine(head, 8f, 1f, 12.4f * s, 13f, -1f, 10f * s, 1.3f, 0.5f, ink)
            } else {
                val socket = head.socket(7.8f, -1f, 11.6f * s, 0.48f)
                c.creatureEye(socket, 5.95f, 4.95f, 0xFF38B6D4.toInt(),
                    pose.gazeX + 0.51f * s, -pose.gazeZ, 0.55f)
                c.localLine(socket, -6.9f * s, -4.1f, 0f, -0.9f * s, -3.74f, 1.4f, 0.3f, 1.4f, ink)
                c.localLine(socket, -6.1f * s, -1.67f, 0f, -3.8f * s, -2.8f, 1.6f, 0.4f, 1.1f, ink)
            }
            val dragging = c.headRig.side == -s
            val listen = lookout * sin(seconds * 4.6f + s * 1.1f)
            val flick = maxOf(0f, sin(seconds * 4.3f + s * 1.8f))
            val twitch = (if (s > 0) pose.earLeft else pose.earRight) * 8f + sin(t * 3.4f + s) * 2f +
                5f * listen + 7f * flick * flick * flick * flick * (graze + forage)
            val tipY = -19f + 10f * pose.rest + 6f * recoil + s * (twitch + 4f * pose.earLag) -
                if (dragging) c.headRig.pullUp else 0f
            val tipX = -5f + 9f * listen - 6f * recoil - 5f * jump + if (dragging) c.headRig.pullX else 0f
            c.part = (-s).toByte()
            fresh = true
            fun ear(u: Float, r: Float, w: Float) {
                section(-6f + (tipX + 6f) * u, -5f + (tipY + 5f) * u, (8f + 24f * u) * s,
                    0f, -r, 0f, frost, dusk, coat, head, crossX = w)
            }
            ear(0f, 3f, 2f)
            ear(0.25f, 5.5f, 4f)
            ear(0.45f, 6f, 4.6f)
            ear(0.7f, 4.6f, 3.8f)
            ear(1f, 0f, 0f)
            c.localLine(head, -0.5f + (tipX + 6f) * 0.4f, tipY * 0.4f - 3f, 17f * s,
                tipX + 1f, tipY + 1f, 30f * s, 3.7f, 0.35f, blue, CREAM_ARGB)
            anchor(if (s > 0) "earL" else "earR", tipX, tipY, 32f * s)
            c.part = 0
            c.polished { antler(s) }
        }
        val y = -45f + sin(t * 2.8f) * 2f
        val x = head.wx(-6f, y, 0f)
        val z = head.wz(-6f, y, 0f)
        c.glowSph(x, head.wy(-6f, y, 0f), z, 14f, SKY_ARGB, 0.48f)
        c.localSph(head, -6f, y, 0f, 5f, dusk)
        c.localSph(head, -5f, y - 0.8f, 1f, 4f, SKY_ARGB)
        c.localSph(head, -5f, y - 2f, 4f, 1.8f, WHITE_ARGB, flat = true)
    }

    /** 两侧共用角枝控制点。眉枝向前，主梁先向外铺开，到角冠处再向内回卷。 */
    private fun antler(s: Int) {
        fun branch(a: Vec3, b: Vec3, end: Vec3, root: Float, tip: Float, base: Int, light: Int) {
            var px = a.x
            var py = a.y
            var pz = a.z * s
            var r = root
            var col = base
            for (i in 1..14) {
                val u = i / 14f
                val v = 1f - u
                val x = a.x * v * v + b.x * 2f * u * v + end.x * u * u
                val y = a.y * v * v + b.y * 2f * u * v + end.y * u * u
                val z = (a.z * v * v + b.z * 2f * u * v + end.z * u * u) * s
                val radius = (root * v + tip * u) * (1f + 0.24f * form.strength)
                val color = mix(base, light, u)
                c.localLine(head, px, py, pz, x, y, z, r, radius, col, color)
                if (radius > 1.18f) {
                    val stripe = mix(color, honey, 0.62f)
                    c.localLine(head, px + r * 0.88f, py, pz, x + radius * 0.88f, y, z,
                        r * 0.21f, radius * 0.21f, stripe)
                    c.localLine(head, px + r * 0.58f, py, pz + s * r * 0.71f,
                        x + radius * 0.58f, y, z + s * radius * 0.71f,
                        r * 0.19f, radius * 0.19f, CREAM_ARGB, gold)
                }
                px = x
                py = y
                pz = z
                r = radius
                col = color
            }
        }
        val amber = mix(gold, 0xffb05a20.toInt(), 0.64f)
        val brow = Vec3(-8f, -25f, 18f)
        val crown = Vec3(-14f, -40f, 41f)
        c.solidOval(-4.6f, -13.1f, 8f * s, 5.4f, 2.7f, 5.3f, honey, head)
        c.solidOval(-4.6f, -14.2f, 8f * s, 5.2f, 2.1f, 5.3f, gold, head)
        branch(Vec3(-3f, -10f, 7f), Vec3(-5f, -21f, 9f), brow, 4.1f, 3.1f, amber, gold)
        branch(brow, Vec3(-12f, -33f, 38f), crown, 3.2f, 2.6f, gold, gold)
        // 悬珠跟随角冠的位置。
        val swing = sin(t * 2.8f + s) * 1.6f
        c.localLine(head, crown.x, crown.y, s * crown.z, crown.x + swing, crown.y + 10f,
            s * crown.z, 0.56f, 0.42f, gold)
        c.localSph(head, crown.x + swing, crown.y + 10f, s * crown.z, 2.7f + 1.8f * form.softness, SKY_ARGB)
        c.localSph(head, crown.x + swing + 1.8f, crown.y + 9f, s * crown.z, 1.1f, WHITE_ARGB)
        if (form.crest > 0f) {
            val a = form.crest
            val tip = Vec3(-9f, -40f - 20f * a, 41f + 16f * a)
            branch(crown, Vec3(-7f, -40f - 4f * a, 41f + 19f * a), tip, 2.4f * a, 0.62f * a, gold, blue)
            c.localSph(head, tip.x, tip.y, tip.z * s, 3.7f * a, SKY_ARGB)
        }
        branch(crown, Vec3(-15f, -53f, 58f), Vec3(-8f, -63f - 9f * form.reach, 40f), 2.7f, 0.55f, gold, white)
        branch(brow, Vec3(3f, -32f, 19f), Vec3(-7f, -44f, 20f), 2.6f, 0.55f, gold, CREAM_ARGB)
        branch(crown, Vec3(-8f, -44f, 27f), Vec3(-9f, -56f, 28f), 2.1f, 0.5f, gold, CREAM_ARGB)
        branch(Vec3(-14f, -47f, 48f), Vec3(-22f, -48f, 54f), Vec3(-19f, -57f, 55f),
            1.9f, 0.55f, gold, white)
    }
}
