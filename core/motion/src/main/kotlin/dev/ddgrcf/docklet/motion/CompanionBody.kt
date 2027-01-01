package dev.ddgrcf.docklet.motion

import dev.ddgrcf.docklet.motion.SculptCanvas.Canvas

/** 身体结构与移动方式独立。例如机甲猫有脚，木枭和宇航员共用机甲关节但不迈步。 */
internal enum class BodyShape(val bias: Float, val rollGain: Float, val pitchGain: Float) {
    BLOCK(0.24f, 0.50f, 0.60f),
    HEAD(0.22f, 0.60f, 0.65f),
    POD(0f, 0.52f, 0.55f),
}

internal enum class Physique { REGULAR, STURDY, ALERT, LIVELY }
internal enum class Footwork { NONE, PIVOT }
internal enum class GrowthMargin { NORMAL, STUDY, LONG, WIDE }

internal interface BodyDynamics {
    val plan: CharacterPlan
    /** 工作节拍已附到姿势，骨架在弹簧积分前补足独有的关节目标。 */
    fun work(pose: StackPose, beat: WorkBeat): StackPose
    fun apply(pose: StackPose, frame: SceneFrame, body: CompanionBody? = null): StackPose
}

internal typealias DrawBody = (Canvas, PixelCharacter, StackPose) -> Unit

internal class BodyRig(val build: BodyShape, val dynamics: BodyDynamics, val draw: DrawBody)

internal class Framing(val scale: Float, val ox: Float, val oy: Float, val yaw: Float = 0f)
internal class ViewAngle(val yaw: Float, val pitch: Float)

/** 唯一的身体定义。调度器、传感器、关节和绘制器都通过同一个条目读取能力。 */
class CompanionBody internal constructor(
    internal val slot: Int,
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
    internal val profile = rig.dynamics.plan.profile
    internal val turnLimit = 0.88f

    init {
        require(mode == Locomotion.GROUND || floats) { id }
        require(!supportsGrip || footwork == Footwork.PIVOT) { id }
        require(profile.actions.isNotEmpty() && profile.actions.distinct().size == profile.actions.size) { id }
    }

    /** 由本模型选择动作、关节和支撑方式，绘制时读取同一帧。 */
    internal fun compose(base: StackPose, frame: SceneFrame): StackPose {
        val animated = if (frame.release != null || frame.state == CompanionState.FREE && frame.intensity > 0f)
            rig.dynamics.plan.animate(this, base, frame.joints()) else base
        return rig.dynamics.apply(animated, frame, this).withTurnSupport(this, frame)
    }

    /** 进入排程前就确定实际动作，保证片段时长与身体实际执行的动作一致。 */
    fun action(request: String): String {
        val clip = if (request == "signature") signature else request
        return when {
            clip == "roar" && signature != "roar" -> "proud"
            mode != Locomotion.GROUND -> mode.action(clip)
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
    val response = 0.30f
    val roll = if (pose.mood == "cartwheel") pose.roll else
        pose.roll * build.rollGain + pose.balanceX * (response - 0.32f * build.rollGain)
    return pose.copy(roll = roll, oriented = true)
}
