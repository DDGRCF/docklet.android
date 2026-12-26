package dev.ddgrcf.sidekick.motion

/** 视线随当前转速先行，头壳跟进，附着件随后回稳。耳侧通道在青蛙和极客上控制眼座和耳罩。 */
internal enum class HeadDynamics(
    override val plan: CharacterPlan,
    private val gazeLead: Float,
    private val neckLead: Float,
    private val drag: Float,
) : BodyDynamics {
    BOT(CharacterPlan.HEAD_BOT, 0.48f, 0.10f, 0.72f),
    KITTY(CharacterPlan.HEAD_KITTY, 0.63f, 0.17f, 1.10f),
    TV(CharacterPlan.HEAD_TV, 0.54f, 0.09f, 1.32f),
    SHIBA(CharacterPlan.HEAD_SHIBA, 0.52f, 0.18f, 0.92f),
    FROG(CharacterPlan.HEAD_FROG, 0.72f, 0.08f, 0.78f),
    PANDA(CharacterPlan.HEAD_PANDA, 0.38f, 0.12f, 1.28f),
    DEV(CharacterPlan.HEAD_DEV, 0.47f, 0.08f, 0.80f),
    SLIME(CharacterPlan.HEAD_SLIME, 0.42f, 0.14f, 1.55f),
    KING(CharacterPlan.HEAD_KING, 0.56f, 0.10f, 1.04f);

    override fun apply(pose: StackPose, frame: SceneFrame): StackPose {
        val awake = (1f - pose.rest).coerceIn(0f, 1f)
        if (awake <= 0f || (frame.turning == 0f && frame.turnBank == 0f && frame.turnLag == 0f)) return pose
        val lead = frame.turning * awake
        val bank = frame.turnBank * awake
        val lag = frame.turnLag * awake
        val lift = when (this) {
            // 机宝的正向指令向外打开灯杆，电视的正向指令向内收拢天线。
            BOT -> -0.10f * bank
            TV -> 0.15f * bank
            // 猫耳先转向，柴犬的厚耳回正时稍微反摆。
            KITTY -> 0.31f * bank + 0.16f * lag
            SHIBA -> 0.21f * bank - 0.24f * lag
            FROG -> -0.42f * bank
            PANDA -> -0.18f * bank
            DEV -> -0.24f * bank - 0.27f * lag
            // 单根嫩芽和整顶皇冠只沿原方向滞后，没有成对关节。
            SLIME, KING -> 0f
        }
        return pose.offsetJoints(
            gaze = lead * gazeLead, swivel = lead * neckLead,
            trail = -(lag + 0.14f * bank) * drag,
            left = -lift, right = lift,
        )
    }
}
