package dev.ddgrcf.docklet.motion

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

    override fun work(pose: StackPose, beat: WorkBeat) = attend(pose, beat)

    override fun apply(pose: StackPose, frame: SceneFrame, body: CompanionBody?) =
        NativeRig.turn(pose, frame, body, 2, ordinal, gazeLead, neckLead, 0f, drag)
}
