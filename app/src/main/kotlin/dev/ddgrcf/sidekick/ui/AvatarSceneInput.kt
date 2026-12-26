package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.motion.CompanionState
import dev.ddgrcf.sidekick.motion.SceneInput
import dev.ddgrcf.sidekick.motion.StackInteraction
import dev.ddgrcf.sidekick.motion.behavior.Feeling

/** 任务和交互决定动作权限。体感单独驱动身体，不会改写审批或叫醒伙伴。 */
internal fun sceneInput(
    phase: String, action: String, interaction: StackInteraction,
    gripping: Boolean, feeling: Feeling, balanceX: Float? = null,
): SceneInput {
    val state = when {
        phase == "approval" || phase == "question" -> CompanionState.WAITING
        phase == "monitoring" -> CompanionState.WATCHING
        phase.isAvatarWorking() -> CompanionState.WORKING
        phase != "idle" -> CompanionState.UNAVAILABLE
        action == "stopped" || action == "sleep_yawn" -> CompanionState.SLEEPING
        action != "idle" || gripping || interaction.dizzy || interaction.tapProgress > 0f ||
            interaction.sendProgress > 0f || interaction.enterProgress < 1f ||
            interaction.typingEnergy > 0f || interaction.surprised -> CompanionState.ENGAGED
        else -> CompanionState.FREE
    }
    return SceneInput(state, feeling, balanceX)
}
