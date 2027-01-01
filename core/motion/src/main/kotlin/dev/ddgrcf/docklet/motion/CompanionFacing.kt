package dev.ddgrcf.docklet.motion

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sign
import kotlin.random.Random

/** 自主转向与检查器相机独立。以屏幕表达状态的机芯只做侧前方的小幅扫视。 */
internal class CompanionFacing(seed: Int, body: CompanionBody) {
    private val frontal = body.build == BodyShape.POD
    private val random = Random(seed)
    private val angles = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0.64f, 0.64f, 1.39f, 1.39f, 2.93f)
    private var next = angles.size
    val motion = TurnMotion(body.mode)

    private fun choose(): Float {
        if (next == angles.size) {
            angles.shuffle(random)
            // 每组从面向人开始，背身后给一次回望的机会。
            val front = angles.indexOfFirst { it == 0f }
            angles[front] = angles[0]
            angles[0] = 0f
            val back = angles.indexOfFirst { it == 2.93f }
            if (back < angles.lastIndex && angles[back + 1] != 0f) {
                val index = angles.indexOfLast { it == 0f }
                angles[index] = angles[back + 1]
                angles[back + 1] = 0f
            }
            next = 0
        }
        val anchor = angles[next++]
        val amount = anchor + (random.nextFloat() - 0.5f) * 0.32f
        // 侧身转到背面时沿当前一侧继续，防止绕远路转一整圈。
        val side = when {
            abs(motion.angle) + amount > PI -> sign(motion.angle)
            random.nextBoolean() -> 1f
            else -> -1f
        }
        return amount * side
    }

    fun aim(free: Boolean, resume: Boolean, entering: Boolean) {
        if (!free && motion.target == 0f && !resume) return
        val target = when {
            !free -> 0f
            frontal && entering -> 0f
            frontal -> (random.nextFloat() - 0.5f) * 0.56f
            resume && next < angles.size -> (random.nextFloat() - 0.5f) * 0.32f
            else -> choose()
        }
        motion.aim(target, leisure = free)
    }
}

/** 模型各自的前轴。抵消雕塑初始的展示角度后，再叠加个人转向和手机姿态。 */
internal fun frontYaw(id: String) = CompanionBody.requireBody(id).frontYaw
