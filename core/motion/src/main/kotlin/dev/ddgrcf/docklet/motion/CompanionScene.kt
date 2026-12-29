package dev.ddgrcf.docklet.motion

import dev.ddgrcf.docklet.motion.behavior.Feeling
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class SceneAction {
    NONE, GRAZE, GLIDE, BANK, SWIM, DIVE, SNIFF, STRETCH, LOOKOUT, PLAY, FORAGE,
    READ, TINKER, SCAN, SIGNAL, ORBIT, REST,
}

enum class CompanionState { FREE, SLEEPING, ENGAGED, WORKING, WAITING, WATCHING, UNAVAILABLE }

/** 只传含义和连续输入。没有消息、工具参数、设备标识或页面名称。 */
data class SceneInput(
    val state: CompanionState = CompanionState.FREE,
    val feeling: Feeling = Feeling.CALM,
    /** 经过个体响应和重力投影的侧向重心。只使用变化量，不重复施加手机偏角。 */
    val balanceX: Float? = null,
)

/** 上一个姿势被高优先级事件打断后，只允许关节收势，不重放旧的动作。 */
data class SceneRelease(
    val action: SceneAction, val seconds: Float, val intensity: Float, val turning: Float = 0f,
)

data class SceneProfile(val actions: List<SceneAction>)

fun sceneProfile(id: String): SceneProfile = CompanionBody.requireBody(id).profile

/** 不可变的一帧。动作时间在切换时归零，身体时钟连续前进，朝向和俯仰单位为弧度。 */
data class SceneFrame(
    val action: SceneAction = SceneAction.NONE,
    val intensity: Float = 0f,
    val seconds: Float = 0f,
    val state: CompanionState = CompanionState.FREE,
    val clock: Float = 0f,
    val yaw: Float = 0f,
    val pitch: Float = 0f,
    val facing: Float = 0f,
    val turning: Float = 0f,
    val release: SceneRelease? = null,
    /** 可见期间实际走过的转角、跟随身体的角度差（弧度）和归一化的侧倾余势。 */
    val turnTravel: Float = 0f,
    val turnLag: Float = 0f,
    val turnBank: Float = turning,
    /** 原动作的颈部下压按打断时的转速收回。腿部仍使用当前转速和实际转角。 */
    val postureTurn: Float = turning,
)

/** 每位伙伴一份记忆。短暂交互不重放上一个片段，离开太久只选择下一段。 */
class CompanionScene(id: String, seed: Int = Random.nextInt()) {
    private val body = CompanionBody.requireBody(id)
    private val facing = CompanionFacing(seed, body.mode)
    private val turn = facing.motion
    private val profile = body.profile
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

    fun sample(actor: PixelCharacter, nowMs: Long, input: SceneInput): SceneFrame {
        val now = maxOf(last, nowMs)
        val gap = now - last
        val resume = last < 0L || gap > 1_500L
        val entering = previous != input.state || resume
        last = now
        if (resume) turn.reset(now, input.balanceX) else turn.advance(now, input.balanceX)
        if (entering || now - started >= duration) {
            facing.aim(input.state == CompanionState.FREE, resume)
            val old = previousFrame
            if (resume) {
                outgoing = null
            } else if (old != null && old.release == null && old.state == CompanionState.FREE &&
                old.intensity > 0.01f) {
                outgoing = SceneRelease(old.action, old.seconds, old.intensity, old.turning)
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
        val aim = body.viewAngle(action)
        val pan = if (action == SceneAction.REST) 0f else 0.055f * sin(seconds * 1.35f)
        val hoofed = body.footwork == Footwork.HOOVES
        val range = if (hoofed) 0.10f else 0.31f
        val k = if (resume) 1f else 1f - kotlin.math.exp(-gap / 320f)
        yaw += ((aim.yaw + pan) * range * weight - yaw) * k
        val elevation = if (hoofed) -0.14f * abs(cos(turn.angle)) else 0f
        pitch += (aim.pitch * weight + elevation - pitch) * k
        // 连续到达的审批、提问和工作信号不重置收势时间。
        val elapsed = now - releasedAt
        if (elapsed >= 320) outgoing = null
        val release = outgoing?.let { it.copy(intensity = it.intensity * (1f - smooth(elapsed / 320f))) }
        return SceneFrame(
            action, weight, seconds, input.state,
            clock = ((now + actor.temperament.offsetMs) % 86_400_000L) * 0.001f,
            yaw = body.frontYaw + turn.angle + yaw, pitch = pitch, facing = turn.angle,
            turning = turn.turning, release = release,
            turnTravel = turn.turnTravel, turnLag = turn.turnLag, turnBank = turn.turnBank,
        ).also { previousFrame = it }
    }

    private fun smooth(value: Float): Float {
        val t = value.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

/** 动作只补充小幅偏转与俯仰，身体朝向独立选择。 */
private val restView = ViewAngle(-0.12f, -0.08f)
private val nearView = ViewAngle(-0.30f, -0.13f)
private val farView = ViewAngle(0.38f, 0.08f)
private val highView = ViewAngle(0.26f, -0.09f)
private val relaxedView = ViewAngle(-0.22f, 0.08f)

private fun CompanionBody.viewAngle(action: SceneAction): ViewAngle {
    val model = rig
    if (model is BodyRig.Anatomy) model.views[action]?.let { return it }
    return when (action) {
        SceneAction.REST -> restView
        SceneAction.SNIFF, SceneAction.FORAGE, SceneAction.READ, SceneAction.TINKER -> nearView
        SceneAction.LOOKOUT, SceneAction.SCAN, SceneAction.BANK -> farView
        SceneAction.ORBIT, SceneAction.PLAY, SceneAction.STRETCH -> highView
        else -> relaxedView
    }
}

/** 收势只提供给关节。外部仍然读到这一帧的真实会话状态。 */
internal fun SceneFrame.joints(): SceneFrame = release?.let {
    copy(action = it.action, seconds = it.seconds, intensity = it.intensity, postureTurn = it.turning, release = null)
} ?: this

fun StackPose.inScene(id: String, frame: SceneFrame): StackPose {
    val body = CompanionBody.requireBody(id)
    return body.compose(this, frame)
}
