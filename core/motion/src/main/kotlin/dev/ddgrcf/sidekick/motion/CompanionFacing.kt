package dev.ddgrcf.sidekick.motion

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sign
import kotlin.random.Random

/** 每个伙伴单独安排朝向。五次正视、两次斜正视、两次侧身、一次背身，次序和停留角度各自变化。 */
internal class CompanionFacing(seed: Int) {
    private val random = Random(seed)
    private val angles = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0.64f, 0.64f, 1.39f, 1.39f, 2.93f)
    private var next = angles.size
    private var from = 0f
    private var target = 0f
    private var started = 0L
    private var duration = 1f
    var angle = 0f
        private set
    var turning = 0f
        private set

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
            abs(angle) + amount > PI -> sign(angle)
            random.nextBoolean() -> 1f
            else -> -1f
        }
        return amount * side
    }

    fun aim(now: Long, free: Boolean, resume: Boolean) {
        if (resume) {
            angle = 0f
            turning = 0f
        }
        if (!free && target == 0f && !resume) return
        from = angle
        target = when {
            !free -> 0f
            resume && next < angles.size -> (random.nextFloat() - 0.5f) * 0.32f
            else -> choose()
        }
        started = now
        // 有任务时尽快回头。空闲时大角度转身要多留几步时间。
        duration = if (free) 520f + abs(target - from) * 435f else 260f + abs(from) * 250f
    }

    fun advance(now: Long) {
        val u = ((now - started) / duration).coerceIn(0f, 1f)
        angle = from + (target - from) * u * u * (3f - 2f * u)
        turning = if (u == 0f || u == 1f) 0f else ((target - from) * (6f * u * (1f - u)) * 400f / duration).coerceIn(-1f, 1f)
    }
}

/** 模型各自的前轴。抵消雕塑初始的展示角度后，再叠加个人转向和手机姿态。 */
internal fun frontYaw(id: String): Float = when {
    id == "spirit_deer" -> -PI.toFloat() * 0.5f
    id == "koi_fish" -> PI.toFloat() * 0.5f
    id == "sprout" -> -0.16f
    HiResSculpt.isCubeHead(id) -> -0.22f
    HiResSculpt.isBlockChar(id) -> -0.24f
    else -> 0f
}
