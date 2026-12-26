package dev.ddgrcf.sidekick.motion

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** 道具和眼睛共用的目标，使用环境绘制的 192 格坐标。 */
internal fun SceneFrame.propX(id: String): Float = when (action) {
    SceneAction.PLAY -> 95f + 39f * sin(seconds * 2.9f)
    SceneAction.SCAN -> 96f + 58f * sin(seconds * 1.65f)
    SceneAction.ORBIT -> 96f + 74f * cos(seconds * 1.65f)
    SceneAction.TINKER -> 105f + 12f * sin(seconds * 3f)
    SceneAction.READ -> 96f
    else -> if (id == "spirit_deer") 141f else {
        val side = if ((id.hashCode() and 1) == 0) 1f else -1f
        96f + 46f * side - parallax * 5f
    }
}

internal fun SceneFrame.propY(): Float = when (action) {
    SceneAction.PLAY -> 158f - abs(sin(seconds * 3.6f)) * 15f
    SceneAction.LOOKOUT -> 43f + 14f * sin(seconds * 2f)
    SceneAction.SNIFF, SceneAction.FORAGE -> 148f
    SceneAction.ORBIT -> 90f + 65f * sin(seconds * 1.65f)
    SceneAction.READ -> 152f
    else -> 139f
}
