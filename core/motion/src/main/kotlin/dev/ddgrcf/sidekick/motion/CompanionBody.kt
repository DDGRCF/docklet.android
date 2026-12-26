package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas

/** 身体结构与移动方式独立。例如机甲猫有脚，木枭和宇航员共用机甲关节但不迈步。 */
internal enum class BodyShape(val bias: Float, val rollGain: Float, val pitchGain: Float) {
    FIGURINE(0f, 0.65f, 0.42f),
    CREATURE(0f, 0.35f, 0.42f),
    BLOCK(0.24f, 0.50f, 0.60f),
    HEAD(0.22f, 0.60f, 0.65f),
}

internal enum class Physique { REGULAR, STURDY, ALERT, LIVELY }
internal enum class Footwork { NONE, PIVOT, HOOVES }
internal enum class GrowthMargin { NORMAL, STUDY, LONG, WIDE }

internal interface BodyDynamics {
    val plan: CharacterPlan
    fun apply(pose: StackPose, frame: SceneFrame): StackPose
}

internal typealias DrawBody = (Canvas, PixelCharacter, StackPose) -> Unit

/** 通用关节在采样时合成，连续脊柱、翼骨、蹄点和水生骨架在绘制时按当前帧解算。 */
internal sealed class BodyRig(val build: BodyShape, val draw: DrawBody) {
    class Joints(build: BodyShape, val dynamics: BodyDynamics, draw: DrawBody) : BodyRig(build, draw)

    class Anatomy(draw: DrawBody, vararg clips: Pair<SceneAction, ViewAngle>) :
        BodyRig(BodyShape.CREATURE, draw) {
        val profile = SceneProfile(clips.map { it.first })
        val views = clips.toMap()
    }
}

internal class Framing(val scale: Float, val ox: Float, val oy: Float)
internal class ViewAngle(val yaw: Float, val pitch: Float)

/** 唯一的身体定义。调度器、传感器、关节和绘制器都通过同一个条目读取能力。 */
class CompanionBody internal constructor(
    val id: String,
    internal val rig: BodyRig,
    val mode: Locomotion,
    internal val framing: Framing,
    val signature: String,
    val burst: String,
    val supportsGrip: Boolean = false,
    internal val physique: Physique = Physique.REGULAR,
    internal val margin: GrowthMargin = GrowthMargin.NORMAL,
    internal val footwork: Footwork = if (mode == Locomotion.GROUND && rig.build != BodyShape.HEAD)
        Footwork.PIVOT else Footwork.NONE,
    internal val frontYaw: Float = -rig.build.bias,
) {
    internal val build get() = rig.build
    val floats get() = footwork == Footwork.NONE
    internal val profile = when (rig) {
        is BodyRig.Joints -> rig.dynamics.plan.profile
        is BodyRig.Anatomy -> rig.profile
    }
    internal val turnLimit = when (build) {
        BodyShape.CREATURE -> 1f
        BodyShape.FIGURINE -> 0.40f
        else -> 0.88f
    }

    init {
        require(mode == Locomotion.GROUND || floats) { id }
        require(!supportsGrip || footwork == Footwork.PIVOT) { id }
        require(profile.actions.isNotEmpty() && profile.actions.distinct().size == profile.actions.size) { id }
    }

    /** 由本模型选择动作、关节和支撑方式，绘制时读取同一帧。 */
    internal fun compose(base: StackPose, frame: SceneFrame): StackPose {
        val pose = when (rig) {
            is BodyRig.Joints -> {
                val animated = if (frame.release != null || frame.state == CompanionState.FREE && frame.intensity > 0f)
                    rig.dynamics.plan.animate(this, base, frame.joints()) else base
                val moved = rig.dynamics.apply(animated, frame)
                // 视线可以先行，颈部只使用自主动作和体感之后剩余的转角。
                val facing = animated.yaw + animated.neck + frame.yaw + build.bias
                val delta = moved.neck - animated.neck
                val remaining = if (delta >= 0f) turnLimit - facing else turnLimit + facing
                if (kotlin.math.abs(delta) <= remaining.coerceAtLeast(0f)) moved
                else moved.copy(neck = animated.neck + kotlin.math.sign(delta) * remaining.coerceAtLeast(0f))
            }
            is BodyRig.Anatomy -> base
        }
        return pose.withTurnSupport(this, frame)
    }

    /** 进入排程前就确定实际动作，保证片段时长与身体实际执行的动作一致。 */
    fun action(request: String): String {
        val clip = if (request == "signature") signature else request
        return when {
            clip == "roar" && signature != "roar" -> "proud"
            mode != Locomotion.GROUND -> mode.action(clip)
            build == BodyShape.CREATURE && (clip == "flip" || clip == "cartwheel") -> "jump"
            build != BodyShape.HEAD -> clip
            clip == "run" -> "dance"
            clip == "squat" -> "nod"
            clip == "jump" -> "bounce"
            else -> clip
        }
    }

    companion object {
        fun find(id: String): CompanionBody? = bodies[id]
        internal fun requireBody(id: String): CompanionBody = bodies.getValue(id)
    }
}

/** 先按身体能力解释移动，再进入混合。自转特技保留完整角度，体感增益独立于自主姿势。 */
internal fun CompanionBody.orient(input: StackPose): StackPose {
    if (input.oriented) return input
    val pose = input.forBody(mode)
    val response = if (footwork == Footwork.HOOVES) 0.15f else 0.30f
    val roll = if (pose.mood == "cartwheel") pose.roll else
        pose.roll * build.rollGain + pose.balanceX * (response - 0.32f * build.rollGain)
    val spin = pose.mood == "spin" || pose.mood == "flip" || pose.mood == "foxfire"
    val yaw = if (spin || build != BodyShape.CREATURE) pose.yaw else pose.yaw * 0.45f + pose.balanceX * 0.20f
    return pose.copy(yaw = yaw, roll = roll, oriented = true)
}

/** 保留已经由触摸、体感或片段占用的行程，惯性只使用剩余范围。 */
internal fun boundedOffset(from: Float, delta: Float, limit: Float = 1f): Float =
    from + delta.coerceIn(minOf(0f, -limit - from), maxOf(0f, limit - from))

internal fun StackPose.offsetJoints(
    gaze: Float, swivel: Float, trail: Float, left: Float = 0f, right: Float = 0f,
): StackPose = copy(
    gazeX = boundedOffset(gazeX, gaze, 1.4f),
    neck = boundedOffset(neck, swivel, 0.4f),
    earLag = boundedOffset(earLag, trail),
    earLeft = boundedOffset(earLeft, left),
    earRight = boundedOffset(earRight, right),
)
