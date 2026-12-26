package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.motion.CompanionState
import dev.ddgrcf.sidekick.motion.SceneInput
import dev.ddgrcf.sidekick.motion.StackInteraction
import dev.ddgrcf.sidekick.motion.behavior.Feeling

/** 将会话、角色、手机、用户输入汇成语义快照。重力可以改变视差，但不会改写审批或叫醒伙伴。 */
internal fun sceneInput(
    phase: String, action: String, interaction: StackInteraction, gravity: GravitySample,
    gripping: Boolean, feeling: Feeling, night: Boolean,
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
    return SceneInput(state, feeling, night, gravity.tiltX, gravity.tiltY, gravity.driftX, gravity.depth)
}
