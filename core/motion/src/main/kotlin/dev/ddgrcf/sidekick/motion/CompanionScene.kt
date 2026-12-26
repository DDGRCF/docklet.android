package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.behavior.Feeling
import kotlin.math.sin

enum class Habitat { MEADOW, FOREST, SKY, POND, REEF, WORKSHOP, ORBIT, STUDY }

enum class SceneAction {
    NONE, GRAZE, GLIDE, BANK, SWIM, DIVE, SNIFF, STRETCH, LOOKOUT, PLAY, FORAGE,
    READ, TINKER, SCAN, SIGNAL, ORBIT, REST,
}

enum class CompanionState { FREE, SLEEPING, ENGAGED, WORKING, WAITING, WATCHING, UNAVAILABLE }

/** 只传含义和连续输入。没有消息、工具参数、设备标识或页面名称。 */
data class SceneInput(
    val state: CompanionState = CompanionState.FREE,
    val feeling: Feeling = Feeling.CALM,
    val night: Boolean = false,
    val tiltX: Float = 0f,
    val tiltY: Float = 0f,
    val driftX: Float = 0f,
    val depth: Float = 0f,
)

/** 上一个姿势被高优先级事件打断后，只允许关节收势，不延续旧的动作和道具。 */
data class SceneRelease(val action: SceneAction, val seconds: Float, val intensity: Float)

data class SceneProfile(val habitat: Habitat, val actions: List<SceneAction>)

fun sceneProfile(id: String): SceneProfile = when (id) {
    "spirit_deer" -> SceneProfile(Habitat.MEADOW, listOf(SceneAction.GRAZE, SceneAction.LOOKOUT, SceneAction.FORAGE))
    "azure_dragon", "frost_dragon", "phoenix" -> SceneProfile(Habitat.SKY, listOf(SceneAction.GLIDE, SceneAction.BANK))
    "ember_dragon", "storm_dragon" -> SceneProfile(Habitat.SKY, listOf(SceneAction.BANK, SceneAction.GLIDE))
    "koi_fish" -> SceneProfile(Habitat.POND, listOf(SceneAction.SWIM, SceneAction.DIVE))
    "star_jellyfish" -> SceneProfile(Habitat.REEF, listOf(SceneAction.DIVE, SceneAction.SWIM))
    else -> characterProfile(id)
}

/** 不可变的一帧。动作时间在切换时归零，环境时间连续前进，镜头单位为弧度。 */
data class SceneFrame(
    val action: SceneAction = SceneAction.NONE,
    val intensity: Float = 0f,
    val seconds: Float = 0f,
    val state: CompanionState = CompanionState.FREE,
    val habitat: Habitat = Habitat.MEADOW,
    val night: Boolean = false,
    val clock: Float = 0f,
    val yaw: Float = 0f,
    val pitch: Float = 0f,
    val parallax: Float = 0f,
    val elevation: Float = 0f,
    val visibility: Float = 1f,
    val release: SceneRelease? = null,
)

/** 每位伙伴一份记忆。短暂交互不重放上一个片段，离开太久只选择下一段。 */
class CompanionScene(private val id: String) {
    private val profile = sceneProfile(id)
    private var previous: CompanionState? = null
    private var outgoing: SceneRelease? = null
    private var releasedAt = 0L
    private var previousFrame: SceneFrame? = null
    private var started = 0L
    private var last = -1L
    private var cursor = -1
    private var duration = 0L
    private var yaw = 0f
    private var pitch = 0f
    private var visibility = 1f

    fun sample(actor: PixelCharacter, nowMs: Long, input: SceneInput): SceneFrame {
        val now = maxOf(last, nowMs)
        val gap = now - last
        val resume = last < 0L || gap > 1_500L
        val entering = previous != input.state || resume
        last = now
        if (entering || now - started >= duration) {
            val old = previousFrame
            if (resume) {
                outgoing = null
            } else if (old != null && old.release == null && old.state == CompanionState.FREE &&
                old.intensity > 0.01f) {
                outgoing = SceneRelease(old.action, old.seconds, old.intensity)
                releasedAt = now
            }
            started = now
            if (input.state == CompanionState.FREE) {
                // 上一个片段决定下一个候选。精力影响步调，生性好奇的个体更爱观察。
                val options = profile.actions
                val curious = input.feeling == Feeling.CURIOUS || actor.temperament.curiosity > 0.75f
                val preferred = if (cursor < 0 && curious) options.indexOf(SceneAction.LOOKOUT) else -1
                cursor = if (preferred >= 0) preferred else (cursor + 1) % options.size
                duration = (5400L + actor.temperament.offsetMs / 3L +
                    if (input.feeling == Feeling.TIRED) 1300L else -(actor.temperament.energy * 900).toLong())
            } else duration = Long.MAX_VALUE
        }
        previous = input.state
        val action = when (input.state) {
            CompanionState.FREE -> profile.actions[cursor]
            CompanionState.SLEEPING -> SceneAction.REST
            else -> SceneAction.NONE
        }
        val age = now - started
        val easeIn = smooth(age / 1050f)
        val easeOut = smooth((duration - age) / 1000f)
        val weight = if (action == SceneAction.NONE) 0f else easeIn * easeOut
        val seconds = age * 0.001f
        val aim = sceneCamera(id, action, weight, seconds)
        val k = if (resume) 1f else 1f - kotlin.math.exp(-gap / 320f)
        yaw += (aim.first - yaw) * k
        pitch += (aim.second - pitch) * k
        val quiet = when (input.state) {
            CompanionState.FREE, CompanionState.SLEEPING -> 1f
            CompanionState.ENGAGED -> 0.75f
            CompanionState.WORKING -> 0.46f
            else -> 0.32f
        }
        visibility += (quiet - visibility) * k
        val parallax = (input.tiltX + input.driftX * 0.6f + yaw * 0.65f).coerceIn(-1f, 1f)
        val elevation = (input.tiltY + input.depth * 0.65f).coerceIn(-1f, 1f)
        // 连续到达的审批、提问和工作信号不重置收势时间。
        val elapsed = now - releasedAt
        if (elapsed >= 320) outgoing = null
        val release = outgoing?.let { it.copy(intensity = it.intensity * (1f - smooth(elapsed / 320f))) }
        return SceneFrame(action, weight, seconds, input.state, profile.habitat, input.night,
            ((now + actor.temperament.offsetMs) % 86_400_000L) * 0.001f,
            yaw, pitch, parallax, elevation, visibility, release).also { previousFrame = it }
    }

    private fun smooth(value: Float): Float {
        val t = value.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

/** 统一构图。身体朝向进入三维投影，场景层按远近产生相对运动，不旋转最终位图。 */
private fun sceneCamera(id: String, action: SceneAction, weight: Float, seconds: Float): Pair<Float, Float> {
    val bank = action == SceneAction.BANK || action == SceneAction.DIVE
    val aim = when (id) {
        "spirit_deer" -> if (action == SceneAction.LOOKOUT) -0.60f to -0.04f else -0.14f to -0.02f
        "azure_dragon" -> if (bank) -0.49f to 0.16f else 0.31f to -0.14f
        "ember_dragon" -> if (bank) -0.40f to 0.21f else 0.16f to -0.12f
        "frost_dragon" -> if (bank) 0.47f to -0.17f else 0.07f to 0.14f
        "storm_dragon" -> if (bank) -0.54f to -0.17f else 0.33f to 0.21f
        "phoenix" -> if (bank) 0.59f to -0.14f else -0.14f to 0.10f
        "koi_fish" -> if (bank) -0.44f to 0.12f else 0.38f to -0.33f
        "star_jellyfish" -> if (bank) -0.30f to 0.07f else 0.45f to -0.38f
        else -> when (action) {
            SceneAction.REST -> -0.12f to -0.08f
            SceneAction.SNIFF, SceneAction.FORAGE, SceneAction.READ, SceneAction.TINKER -> -0.30f to -0.13f
            SceneAction.LOOKOUT, SceneAction.SCAN, SceneAction.BANK -> 0.38f to 0.08f
            SceneAction.ORBIT, SceneAction.PLAY, SceneAction.STRETCH -> 0.26f to -0.09f
            else -> -0.22f to 0.08f
        }
    }
    val base = if (id == "spirit_deer") -0.32f else 0f
    val pan = if (action == SceneAction.REST) 0f else 0.055f * sin(seconds * 1.35f)
    return (base + (aim.first + pan - base) * weight) to (aim.second * weight)
}

/** 收势只提供给关节。背景、道具与外部读到的仍然是这一帧的真实会话状态。 */
internal fun SceneFrame.joints(): SceneFrame = release?.let {
    copy(action = it.action, seconds = it.seconds, intensity = it.intensity, release = null)
} ?: this

fun StackPose.inScene(id: String, frame: SceneFrame): StackPose {
    val pose = if (frame.release != null || (frame.state == CompanionState.FREE && frame.intensity > 0f))
        characterScene(id, frame.joints()) else this
    return pose.copy(scene = frame)
}
