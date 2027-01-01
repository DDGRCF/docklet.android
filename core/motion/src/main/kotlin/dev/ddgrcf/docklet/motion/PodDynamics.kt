package dev.ddgrcf.docklet.motion

/** 小泊按头部的柔软度和轮廓分配转身幅度。关节共享同一条会话时间线。 */
internal enum class PodDynamics(
    override val plan: CharacterPlan,
    private val gaze: Float,
    private val neck: Float,
    private val bank: Float,
    private val trail: Float,
    val winkPeak: Float,
) : BodyDynamics {
    ARC(CharacterPlan.POD_ARC, 0.48f, 0.15f, 0.26f, 0.80f, 0.39f),
    PLUME(CharacterPlan.POD_PLUME, 0.59f, 0.16f, 0.50f, 1.15f, 0.28f),
    TIDE(CharacterPlan.POD_TIDE, 0.41f, 0.11f, 0.24f, 0.91f, 0.51f),
    ORBIT(CharacterPlan.POD_ORBIT, 0.56f, 0.10f, 0.36f, 0.72f, 0.61f),
    FOLIO(CharacterPlan.POD_FOLIO, 0.65f, 0.20f, 0.34f, 0.84f, 0.35f),
    BUOY(CharacterPlan.POD_BUOY, 0.45f, 0.09f, 0.53f, 1.20f, 0.43f),
    COMPASS(CharacterPlan.POD_COMPASS, 0.71f, 0.12f, 0.35f, 0.62f, 0.30f),
    LOOP(CharacterPlan.POD_LOOP, 0.51f, 0.15f, 0.23f, 0.78f, 0.53f),
    BUD(CharacterPlan.POD_BUD, 0.62f, 0.19f, 0.42f, 1.28f, 0.47f);

    override fun work(pose: StackPose, beat: WorkBeat): StackPose {
        // 审批前倾，提问侧耳。两侧绒瓣的摆幅由各自的柔软度决定。
        val reach = when (beat.action) {
            "approval" -> 0.52f + 0.24f * beat.pulse * trail
            "question" -> 0.35f + 0.13f * beat.pulse
            "dispatch" -> beat.pulse
            else -> 0.12f * beat.pulse
        }
        return pose.copy(
            reach = reach, pawL = 0f, pawR = 0f,
            earLeft = if (beat.action == "question") 0.24f * beat.pulse * trail else 0f,
            earRight = 0.12f * beat.scan * beat.attention * trail,
        )
    }

    override fun apply(pose: StackPose, frame: SceneFrame, body: CompanionBody?) =
        NativeRig.turn(pose, frame, body, 3, ordinal, gaze, neck, bank, trail)
}
