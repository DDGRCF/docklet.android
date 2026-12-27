package dev.ddgrcf.sidekick.motion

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
    PANDA(CharacterPlan.PANDA, 0.47f, 0.12f, 0.34f, 0.15f, 0.58f),     // 绒耳先向转身内侧收拢
    CAPYBARA(CharacterPlan.CAPYBARA, 0.35f, 0.10f, 0.21f, 0.12f, 0.38f), // 短耳轻晃
    TIGER(CharacterPlan.TIGER, 0.67f, 0.14f, 0.29f, 0.15f, 0.43f),      // 圆耳
    LION(CharacterPlan.LION, 0.39f, 0.10f, 0.13f, 0.14f, 1.03f),       // 鬃毛、额发和尾毛
    ROBOT(CharacterPlan.ROBOT, 0.74f, 0.08f, 0.12f, 0.26f, 0.28f),      // 两段天线
    CAT(CharacterPlan.CAT, 0.64f, 0.18f, 0.32f, 0.09f, 0.46f),
    DOG(CharacterPlan.DOG, 0.42f, 0.21f, 0.08f, 0.24f, 1.12f),        // 垂耳
    BUNNY(CharacterPlan.BUNNY, 0.45f, 0.11f, 0.24f, 0.16f, 1.25f),      // 长耳
    FOX(CharacterPlan.FOX, 0.62f, 0.19f, 0.22f, 0.14f, 0.61f),
    NINE_TAIL_FOX(CharacterPlan.NINE_TAIL_FOX, 0.52f, 0.23f, 0.17f, 0.12f, 0.54f);

    override fun apply(pose: StackPose, frame: SceneFrame, body: CompanionBody?) =
        NativeRig.turn(pose, frame, body, 0, ordinal, gaze, neck, bank, trail, listen)
}

/** 局部关节共享时间线的惯性，绘制不推进时钟。 */
internal val StackPose.figurineTrail get() = (scene?.turnLag ?: 0f) * (1f - rest)
internal val StackPose.figurineBank get() = (scene?.turnBank ?: 0f) * (1f - rest)
