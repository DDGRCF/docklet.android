package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.motion.CompanionState
import dev.ddgrcf.sidekick.motion.CompanionInput
import dev.ddgrcf.sidekick.motion.StackInteraction
import dev.ddgrcf.sidekick.motion.behavior.Feeling

/** 任务和交互决定动作权限。体感单独驱动身体，不会改写审批或叫醒伙伴。 */
internal fun sceneInput(
    phase: String, action: String, interaction: StackInteraction,
    feeling: Feeling, motion: StackInteraction? = null,
    offsetMs: Long = 0L, localMs: Long? = null,
): CompanionInput {
    val state = when {
        phase == "approval" || phase == "question" -> CompanionState.WAITING
        phase == "monitoring" -> CompanionState.WATCHING
        phase.isAvatarWorking() -> CompanionState.WORKING
        phase != "idle" -> CompanionState.UNAVAILABLE
        else -> CompanionState.FREE
    }
    return CompanionInput(state, action, interaction, motion, feeling, offsetMs, localMs)
}
