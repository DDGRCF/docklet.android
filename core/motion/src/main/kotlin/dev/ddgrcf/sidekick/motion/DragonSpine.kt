package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import kotlin.math.*

private const val TAU = 6.2831855f
private const val SAMPLES = 256

/** 巡游路径和龙身的静息尺寸。角间距只用于推算节长，转弯时按变形后的实际路程排布。 */
internal enum class DragonFlight(
    val joints: Int, val thickness: Float, val speed: Float, val step: Float,
    val cadence: Float, val dive: Float, val rise: Float, val bank: Float,
    curve: (Float) -> Vec3,
) {
    AZURE(28, 0.96f, 0.72f, 0.135f, 1.46f, 58f, 11f, 0.44f, { u ->
        Vec3(sin(u) * 68f, sin(u * 2f) * 22f + cos(u) * 8f - 4f, cos(u) * 24f + sin(u * 2f) * 6f)
    }),
    EMBER(27, 1.04f, 0.92f, 0.155f, 1.74f, 39f, 17f, 0.53f, { u ->
        Vec3(cos(u) * 52f + sin(u * 2f) * 10f, sin(u) * 18f + cos(u * 2f) * 14f - 6f, sin(u) * 32f)
    }),
    FROST(29, 0.90f, 0.56f, 0.165f, 1.22f, 29f, 8f, 0.62f, { u ->
        Vec3(cos(u) * 54f, sin(u) * 38f + cos(u * 2f) * 4f, sin(u * 2f) * 16f)
    }),
    STORM(28, 0.95f, 1.15f, 0.140f, 2.24f, 48f, 12f, 0.68f, { u ->
        Vec3(sin(u) * 68f, sin(u * 2f) * 20f - 4f, cos(u) * 20f - sin(u * 2f) * 8f)
    });

    // 静态轨迹只建表一次。插值写入画布的暂存点，循环首尾严格重合。
    private val knots = Array(SAMPLES + 1) { i -> curve(0.6f + TAU * (i % SAMPLES) / SAMPLES) }
    private val distance = FloatArray(knots.size)
    val length: Float

    init {
        for (i in 1..SAMPLES) distance[i] = distance[i - 1] + (knots[i] - knots[i - 1]).len()
        length = distance.last() * step / TAU
    }

    fun sample(phase: Float, out: Vec3) {
        val cycle = phase / TAU
        val arc = (cycle - floor(cycle)) * distance.last()
        val index = distance.binarySearch(arc)
        val i = (if (index < 0) -index - 1 else index).coerceIn(1, SAMPLES)
        val u = (arc - distance[i - 1]) / (distance[i] - distance[i - 1])
        val a = knots[i - 1]
        val b = knots[i]
        out.set(a.x + (b.x - a.x) * u, a.y + (b.y - a.y) * u, a.z + (b.z - a.z) * u)
    }
}

/** 每个画布复用一份空间。所有关节由当前姿态重建，列表线程上交错绘制不同角色不会串帧。 */
internal class DragonSpine {
    companion object {
        const val SIDES = 18
        val radial = FloatArray(SIDES) { cos(it * PI * 2 / SIDES).toFloat() }
        val lateral = FloatArray(SIDES) { sin(it * PI * 2 / SIDES).toFloat() }
    }

    private val capacity = DragonFlight.entries.maxOf { it.joints }
    val points = Array(capacity) { Vec3() }
    private val guide = Array(capacity) { Vec3() }
    val look = Vec3()
    val ringA = Array(SIDES) { Vec3() }
    val ringB = Array(SIDES) { Vec3() }
    var turnIn = 0f
        private set

    fun solve(c: Canvas, flight: DragonFlight, pose: StackPose) {
        val reach = maxOf(pose.depth, pose.reach)
        val drive = reach - maxOf(-pose.depth, pose.compress)
        val wave = pose.animSec * flight.speed * 4.6f
        val scene = pose.scene
        val cruise = if (scene?.action == SceneAction.GLIDE) scene.intensity else 0f
        val bank = if (scene?.action == SceneAction.BANK) scene.intensity else 0f
        val cycle = (scene?.seconds ?: 0f) * flight.cadence
        val awake = 1f - pose.rest
        val steering = (scene?.turning ?: 0f) * awake
        val lean = (scene?.turnBank ?: 0f) * awake
        val lag = (scene?.turnLag ?: 0f) * awake
        turnIn = (bank * sin(cycle) + lean * 0.55f).coerceIn(-1f, 1f)
        val lead = (pose.orbitSec * flight.speed * 1.15f) % TAU
        for (i in 0 until flight.joints) {
            val s = i.toFloat() / (flight.joints - 1)
            val neck = (1f - s) * (1f - s)
            val g = guide[i]
            flight.sample(lead - i * flight.step + drive * neck * 0.14f, g)
            val p = points[i].set(g.x, g.y, g.z)
            val swing = sin(wave - s * 6f) * (1.6f + pose.excitement * 3f) * awake * pose.motionScale
            val chest = neck * neck
            p.x += (4f * pose.balanceX + 8f * steering) * neck - (10f * pose.earLag + 6f * lean) * s * s
            p.x *= 1f - 0.09f * chest
            p.y += swing + neck * (4f * pose.balanceY + 6f * pose.rest - 7f * reach) + 4f * pose.stride * s - 8f * chest
            p.z += chest * (34f - p.z * 0.64f + pose.depth * 15f + 5f * pose.reach) + s * s * 7f * pose.stepLift
            if (cruise > 0f || bank > 0f) {
                val local = cycle - 2.4f * s
                val climb = sin(local)
                p.y -= flight.rise * climb * (cruise + 0.4f * bank) * (0.4f + 0.6f * neck)
                p.z -= flight.dive * (0.5f - 0.5f * cos(local)) * neck * (cruise + 0.64f * bank)
                val angle = flight.bank * bank * climb
                val ca = cos(angle)
                val sa = sin(angle)
                val y = p.y
                p.y = ca * y - sa * p.z
                p.z = sa * y + ca * p.z
            }
            // 头部随当前方向，肩背随侧倾，尾部在转身结束后才赶上。局部反转抵消一部分整体偏航。
            if (lag != 0f) {
                val angle = lag * s * s * (3f - 2f * s)
                val ca = cos(angle)
                val sa = sin(angle)
                val x = p.x
                p.x = ca * x - sa * p.z
                p.z = sa * x + ca * p.z
            }
        }
        val head = points[0]
        val neck = points[4]
        val range = 1.09f - 0.82f * cos(scene?.facing ?: 0f).coerceAtLeast(0f)
        val turn = range * tanh((head.x - neck.x) * 0.075f) + pose.neck * 0.32f + pose.gazeX * 0.07f +
            0.24f * turnIn + 0.32f * steering
        val pitch = (head.y - neck.y) * 0.009f - pose.gazeZ * 0.09f + 0.14f * pose.rest
        look.set(sin(turn), pitch, cos(turn) + pose.depth * 0.25f)
        clearFace(c, flight, maxOf(cruise + bank, abs(steering), abs(lean)))
        fit(flight)
    }

    /** 正面回环时将可能挡住眼鼻的躯干沿视线让到后方，随后一起约束节长。 */
    private fun clearFace(c: Canvas, flight: DragonFlight, weight: Float) {
        val front = weight * (c.m22 * 2f).coerceIn(0f, 1f)
        if (front == 0f) return
        val head = points[0]
        val tight = flight == DragonFlight.STORM
        val transition = if (tight) 5f else 8f
        var clearance = 0f
        for (i in (if (tight) 4 else 6) until flight.joints) {
            val dx = points[i].x - head.x - look.x * 13f
            val dy = points[i].y - head.y - look.y * 13f
            val dz = points[i].z - head.z - look.z * 13f
            val depth = c.m20 * dx + c.m21 * dy + c.m22 * dz
            val distance = sqrt(maxOf(0f, dx * dx + dy * dy + dz * dz - depth * depth))
            val overlap = ((49f - distance) / 23f).coerceIn(0f, 1f)
            clearance = maxOf(clearance, (depth + 18f) * overlap * overlap * (3f - 2f * overlap))
        }
        if (clearance == 0f) return
        for (i in 2 until flight.joints) {
            val u = ((i - 1f) / transition).coerceAtMost(1f)
            val offset = front * minOf(clearance, 68f) * u * u * (3f - 2f * u)
            points[i].x -= c.m20 * offset
            points[i].y -= c.m21 * offset
            points[i].z -= c.m22 * offset
        }
    }

    /**
     * 以头为固定端，沿变形后的局部切线依次投影到静息节长。仅回收一部分上一节的位置偏差，
     * 避免大幅俯冲把误差全堆到尾端。赤焰龙急转时，用原航迹限制切线反向，防止脊柱折返穿过自身。
     */
    private fun fit(flight: DragonFlight) {
        var x = points[0].x
        var y = points[0].y
        var z = points[0].z
        for (i in 1 until flight.joints) {
            val prev = points[i - 1]
            val p = points[i]
            var dx = p.x - x + 0.22f * (x - prev.x)
            var dy = p.y - y + 0.22f * (y - prev.y)
            var dz = p.z - z + 0.22f * (z - prev.z)
            x = p.x
            y = p.y
            z = p.z

            val gx = guide[i].x - guide[i - 1].x
            val gy = guide[i].y - guide[i - 1].y
            val gz = guide[i].z - guide[i - 1].z
            val g2 = gx * gx + gy * gy + gz * gz
            val along = dx * gx + dy * gy + dz * gz
            val correction = maxOf(0f, 0.62f * flight.length * sqrt(g2) - along) / g2
            dx += gx * correction
            dy += gy * correction
            dz += gz * correction
            val scale = flight.length / sqrt(dx * dx + dy * dy + dz * dz)
            p.set(prev.x + dx * scale, prev.y + dy * scale, prev.z + dz * scale)
        }
    }
}
