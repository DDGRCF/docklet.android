package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import dev.ddgrcf.sidekick.motion.growth.Evolution
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** 从同一帧的身体时钟和转弯惯性解算翼骨、尾舵。重复绘制或切换页面不会多推进一拍。 */
internal class PhoenixMotion(private val pose: StackPose, private val form: Evolution) {
    private val scene = pose.scene
    private val t = pose.animSec
    private val rest = pose.rest
    private val active = 1f - rest
    val reach = pose.reach.coerceIn(0f, 1f)
    val recoil = (-pose.depth).coerceIn(0f, 1f)
    val cruise = if (scene?.action == SceneAction.GLIDE) scene.intensity else 0f
    val circling = if (scene?.action == SceneAction.BANK) scene.intensity else 0f
    val air = (scene?.seconds ?: 0f) * 1.35f
    val steering = (scene?.turning ?: 0f) * active
    private val roll = (scene?.turnBank ?: 0f) * active
    private val lag = (scene?.turnLag ?: 0f).coerceIn(-0.45f, 0.45f) * active
    // 头颈先转向，胸带跟随平滑后的滚转量。停止转身时，翼根和尾尖分别收势。
    val turn = (circling * sin(air) + 0.78f * roll).coerceIn(-1f, 1f)
    val bank = pose.balanceX * 0.22f + active * pose.motionScale * sin(t * 2.2f) * 0.07f + turn * 0.23f

    private fun smooth(x: Float): Float {
        val u = x.coerceIn(0f, 1f)
        return u * u * (3f - 2f * u)
    }

    // 自发滑翔的进出先减速。下拍快而舒展，上拍慢且收腕，滑翔期间也保留节拍。
    val glide = maxOf(
        smooth((sin(t * 1.48f - 1.4f) - 0.24f) * 1.6f), reach,
        maxOf(recoil * 0.94f, cruise * (0.86f + 0.10f * cos(air))),
    ) * (1f - pose.excitement)
    private val beat = t * (7.4f - form.maturity * 0.7f)
    val phase = beat + 0.32f * (1f - cos(beat))
    val power = active * pose.motionScale * (1f - glide * 0.93f) * (1f - pose.focus * 0.25f)
    val lift = power * sin(phase - 0.68f)
    val y = -4f - lift * 7.2f + 2.4f * pose.motionScale * sin(t * 2.1f) + rest * 7f

    /** u 从尾综骨延伸到羽眼。转弯时根部随躯干，越靠末端保留的旧航向越多。 */
    fun rudder(u: Float): Float = circling * sin(air - 1.24f * u) +
        u * ((1f - 0.75f * u) * roll + u * lag * 1.7f)

    fun tailLift(u: Float): Float = power * sin(phase - 0.68f - 0.98f * u) * 5f

    inner class Wing(private val side: Float) {
        private val inside = (-side * turn).coerceAtLeast(0f)
        private val outside = (side * turn).coerceAtLeast(0f)
        // 内翼收窄，外翼保持展长。压弯幅度取决于滚转，停转后逐渐解除。
        private val recovery = smooth(-sin(phase - 0.08f)) * power * (1f - 0.52f * reach)
        val fold = (recovery * (1f - 0.34f * outside) + recoil * 0.62f + inside * 0.5f).coerceIn(0f, 1f)
        private val gesture = (pose.pawR - pose.pawL).coerceIn(-4f, 4f) * 0.05f * active
        private val trim = (side * (bank + gesture) - pose.balanceY * 0.10f + 0.12f * reach).coerceIn(-0.4f, 0.4f)
        // 肩、肘、腕依次滞后。每段相对前一段限幅，避免强体感与收翼叠加时反折。
        val upper = (-0.53f - 0.39f * power * cos(phase + 0.27f) - rest * 0.35f - trim + 0.19f * cruise)
            .coerceIn(-1.32f, 0.50f)
        val fore = (-0.36f - 0.78f * power * cos(phase - 0.18f) + rest * 1.06f - trim + 0.16f * cruise)
            .coerceIn(upper - 0.68f, upper + 1.60f).coerceIn(-1.39f, 1.15f)
        val hand = (-0.06f - 0.72f * power * cos(phase - 0.53f) + fold * 0.92f + rest * 1.54f - trim)
            .coerceIn(fore - 0.42f, fore + 1.26f).coerceIn(-1.26f, 1.61f)

        // 下拍时翼腕向前扫，上拍沿纵深收回。约束前后位移，骨长始终不变。
        private val sweep = 4.6f * power * sin(phase - 0.26f) + 4f * side * turn
        val shoulder = Vec3(8f * side, y - 5f - side * turn * 2.5f, 1f)
        val elbow = bone(shoulder, 27f + 3f * form.strength, upper, -12f - 7f * fold - 3f * cruise + sweep * 0.45f)
        val wrist = bone(elbow, 31f + 4f * form.reach, fore,
            13f + 9f * fold + 6f * rest + 6f * reach - 6f * cruise + sweep * 0.55f)
        val finger = bone(wrist, 22f, hand, -6f - 10f * fold + 14f * reach - 5f * cruise + sweep * 0.35f)

        private fun bone(from: Vec3, length: Float, angle: Float, depth: Float, out: Vec3 = Vec3()): Vec3 {
            val z = depth.coerceIn(-0.88f * length, 0.88f * length)
            val span = sqrt(length * length - z * z)
            return out.set(from.x + side * span * cos(angle), from.y + span * sin(angle), from.z + z)
        }

        // 初级飞羽随翼腕被动扭转。最外层羽尖滞后最明显，滑翔时保持小幅修正。
        private val flex = power * sin(phase - 0.53f)
        val twist = side * (0.48f * flex + 0.18f * glide - 0.15f * fold)

        private val spread = ((1.34f - hand) * (1f - fold * 0.44f) + 0.27f * rest).coerceAtLeast(0.18f)

        fun primaryTip(u: Float, out: Vec3 = Vec3()): Vec3 {
            val angle = hand + spread * (1f - u) + 0.08f * cruise * sin(air - 1.4f * u) - 0.12f * u * flex
            val depth = -20f - fold * 12f - rest * 7f + 5f * u + 25f * reach - 11f * u * cruise +
                u * (sweep - 5f * inside)
            return bone(wrist, 42f + 24f * u + 7f * form.reach * u, angle, depth, out)
        }
    }
}
