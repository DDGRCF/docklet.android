package dev.ddgrcf.sidekick.motion

import kotlin.math.cos
import kotlin.math.sin

/**
 * 眼睛先看向目标，颈部在剩余角度内跟上。转弯内侧的一只耳朵先收拢，
 * 其余软组织受侧倾和转向余势牵引。所有参数都作用于局部关节。
 */
internal enum class FigurineDynamics(
    override val plan: CharacterPlan,
    private val gaze: Float,
    private val neck: Float,
    private val listen: Float,
    private val bank: Float,
    private val trail: Float,
) : BodyDynamics {
    DINO(CharacterPlan.DINO, 0.36f, 0.13f, 0f, 0.12f, 0.72f),          // 额冠
    DRAGON(CharacterPlan.DRAGON, 0.53f, 0.17f, 0f, 0.07f, 0.34f),         // 短角
    TIGER(CharacterPlan.TIGER, 0.67f, 0.14f, 0.29f, 0.15f, 0.43f),      // 圆耳
    LION(CharacterPlan.LION, 0.39f, 0.10f, 0.13f, 0.14f, 1.03f),       // 鬃毛、额发和尾毛
    ROBOT(CharacterPlan.ROBOT, 0.74f, 0.08f, 0.12f, 0.26f, 0.28f),      // 两段天线
    CAT(CharacterPlan.CAT, 0.64f, 0.18f, 0.32f, 0.09f, 0.46f),
    DOG(CharacterPlan.DOG, 0.42f, 0.21f, 0.08f, 0.24f, 1.12f),        // 垂耳
    BUNNY(CharacterPlan.BUNNY, 0.45f, 0.11f, 0.24f, 0.16f, 1.25f),      // 长耳
    FOX(CharacterPlan.FOX, 0.62f, 0.19f, 0.22f, 0.14f, 0.61f),
    NINE_TAIL_FOX(CharacterPlan.NINE_TAIL_FOX, 0.52f, 0.23f, 0.17f, 0.12f, 0.54f);

    override fun apply(pose: StackPose, frame: SceneFrame): StackPose {
        val awake = 1f - pose.rest
        if (awake <= 0f || (frame.turning == 0f && frame.turnBank == 0f && frame.turnLag == 0f)) return pose
        val lead = frame.turning * awake
        val lag = (bank * frame.turnBank + trail * frame.turnLag) * awake
        return pose.offsetJoints(
            gaze = lead * gaze, swivel = lead * neck, trail = -lag,
            left = maxOf(0f, -lead) * listen, right = -maxOf(0f, lead) * listen,
        )
    }
}

/** 长尾绕尾根保持原有水平半径。每一段的输入为相对上一个关节的静止偏移。 */
internal inline fun tailJoint(x: Float, z: Float, dx: Float, dz: Float, lag: Float, place: (Float, Float) -> Unit) {
    val cs = cos(lag)
    val sn = sin(lag)
    place(x + dx * cs - dz * sn, z + dz * cs + dx * sn)
}

/** 局部关节共享时间线的惯性，绘制不推进时钟。 */
internal val StackPose.figurineTrail get() = (scene?.turnLag ?: 0f) * (1f - rest)
internal val StackPose.figurineBank get() = (scene?.turnBank ?: 0f) * (1f - rest)
