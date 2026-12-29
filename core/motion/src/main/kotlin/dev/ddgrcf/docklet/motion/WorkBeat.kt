package dev.ddgrcf.docklet.motion

import kotlin.math.abs
import kotlin.math.sin

/**
 * 一帧工作的意图。共用节拍只描述注意方向与蓄势。触键由使用实体按键的骨架主动取样。
 * time 是角色自己的连续时钟，短片段的包络另算，换状态不会把身体时钟拨回零。
 */
internal class WorkBeat private constructor(
    val action: String, val time: Float, val attention: Float,
    private val busy: Float, val scan: Float, val pulse: Float,
    val elevation: Float, val weight: Float,
) {
    fun keyStroke() = if (busy > 0f) sin(time * 12.8f + 0.42f * sin(time * 3.7f)) * busy else 0f

    companion object {
        private fun ease(x: Float): Float {
            val u = x.coerceIn(0f, 1f)
            return u * u * (3f - 2f * u)
        }

        // 两端有停留的移视。阅读时沿行前进、快速回到下一行，检索时左右往返。
        private fun sweep(u: Float, forward: Float) =
            2f * (ease(u / forward) - ease((u - forward) / (1f - forward))) - 1f

        fun sample(
            action: String, time: Float, progress: Float, weight: Float, input: StackInteraction,
        ): WorkBeat? {
            val attention = 1f - maxOf(input.gazePriority, abs(input.lookX), abs(input.lookY)).coerceIn(0f, 1f)
            fun beat(scan: Float, elevation: Float, pulse: Float, busy: Float = 0f) =
                WorkBeat(action, time, attention, busy, scan, pulse, elevation, weight)
            return when (action) {
                "working" -> {
                    // 一小段连续操作，收手检查，随后接上下一段。变速来自 MotionTrack 的输入流量。
                    val u = (time % 2.85f) / 2.85f
                    val busy = ease(u / 0.07f) * (1f - ease((u - 0.69f) / 0.13f))
                    val charge = ease(u / 0.52f) * (1f - ease((u - 0.59f) / 0.23f))
                    beat(0.46f * sweep(u, 0.76f), -0.14f - 0.44f * busy, charge, busy)
                }
                "thinking" -> {
                    val reflect = ease(0.5f + 0.65f * sin(time * 1.8f))
                    beat(-0.28f - 0.48f * reflect, 0.35f + 0.43f * reflect, reflect)
                }
                "read" -> {
                    val line = (time % 1.46f) / 1.46f
                    beat(0.87f * sweep(line, 0.81f), -0.58f + 0.12f * sin(time * 2.15f), ease((line - 0.72f) / 0.13f) * ease((1f - line) / 0.14f))
                }
                "search" -> {
                    val scan = sin(6.2831855f * progress)
                    beat(scan, 0.12f * scan, abs(scan))
                }
                "summarizing" -> {
                    val u = (time % 2.6f) / 2.6f
                    val collect = ease((u - 0.4f) / 0.2f) * ease((0.94f - u) / 0.18f)
                    beat(0.64f * sweep(u, 0.6f), -0.35f + 0.38f * collect, collect)
                }
                "dispatch" -> {
                    val send = sin(progress * kotlin.math.PI.toFloat()).coerceAtLeast(0f)
                    beat(0.94f * send, 0.16f * send, send)
                }
                "monitoring" -> {
                    val scan = sweep((time % 3.8f) / 3.8f, 0.5f)
                    beat(0.78f * scan, 0.12f, abs(scan))
                }
                "approval" -> beat(0f, 0.35f, ease((sin(time * 2.2f) - 0.36f) / 0.64f))
                "question" -> {
                    val listen = 0.5f + 0.5f * sin(time * 2.65f)
                    beat(0.17f * listen, 0.24f + 0.17f * listen, listen)
                }
                else -> null
            }
        }
    }

    /** 主动触摸和体感另行叠加。眼睛转得比头快，身体只跟随目标的一小部分。 */
    val yaw: Float get() = attention * when (action) {
        "question" -> 0.15f + 0.055f * pulse
        "approval" -> 0f
        "thinking", "search", "monitoring", "dispatch" -> 0.23f * scan
        else -> 0.10f * scan
    }

    fun pose(body: CompanionBody?, p: StackPose): StackPose {
        val tilt = when (action) {
            "question" -> 0.10f + 0.055f * pulse
            "thinking" -> -0.055f * pulse
            else -> 0f
        }
        val target = p.copy(
            taskWeight = 1f, taskPulse = pulse, taskScan = scan * attention,
            neck = p.neck + 0.14f * scan * attention,
            roll = p.roll + tilt * attention,
            pitch = p.pitch - 0.09f * elevation * attention,
            gazeX = p.gazeX + 1.30f * scan * attention,
            gazeZ = p.gazeZ + elevation * attention,
            focus = when (action) {
                "approval" -> 0.25f
                "question" -> 0.32f + 0.18f * pulse
                "summarizing", "dispatch" -> 0.62f
                "thinking" -> 0.57f + 0.26f * pulse
                else -> p.focus
            },
        )
        val posed = when {
            body == null -> target
            body.slot in 9..17 -> body.creatureWork(target, this)
            body.build == BodyShape.FIGURINE -> body.figurineWork(target, this)
            body.build == BodyShape.BLOCK || body.build == BodyShape.HEAD -> body.blockWork(target, this)
            else -> target
        }
        // 搜索、分派为单次动作。首尾目标回到原姿势，禁止结束后留住最后一个探身。
        return if (weight == 1f) posed else PixelStack.lerpPose(p, posed, weight)
    }
}
