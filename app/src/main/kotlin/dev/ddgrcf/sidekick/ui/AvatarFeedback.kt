package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.motion.Locomotion

// 只有带手臂的地面模型进入抓边和落地状态。
internal fun supportsGrip(id: String): Boolean = when (id) {
    "dino", "tiger", "lion", "robot", "cat", "dog", "bunny", "fox",
    "cube_bot", "cube_tv", "cube_cat", "sprout" -> true
    else -> false
}

/** 没有落脚点的形象用漂浮、摆动和发光替代地面反馈。 */
internal fun floats(id: String) = id.startsWith("head_") || Locomotion.of(id) != Locomotion.GROUND

internal fun bodyAction(id: String, action: String): String {
    val speciesAction = Locomotion.actionFor(id, action)
    return when {
        action == "roar" && id != "dino" && id != "cube_dino" -> "proud"
        speciesAction != action -> speciesAction
        !floats(id) -> action
        action == "run" -> "dance"
        action == "squat" -> "nod"
        action == "jump" -> "bounce"
        else -> action
    }
}
