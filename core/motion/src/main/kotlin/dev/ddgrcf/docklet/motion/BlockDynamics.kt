package dev.ddgrcf.docklet.motion

/**
 * 方块伙伴的局部关节。转速驱动视线和颈轴，侧倾带动短连杆，长附件还保留上一段转角。
 * earLag 是现有骨架的附属件偏转量，朝向、步态和手势仍归各自的上游输入控制。
 */
internal enum class BlockDynamics(
    override val plan: CharacterPlan,
    private val gazeLead: Float,
    private val neckLead: Float,
    private val bankDrag: Float,
    private val trailDrag: Float,
) : BodyDynamics {
    BOT(CharacterPlan.CUBE_BOT, 0.43f, 0.14f, 0.24f, 0.42f),     // 短灯杆
    TV(CharacterPlan.CUBE_TV, 0.57f, 0.10f, 0.15f, 0.96f),      // 长天线
    KNIGHT(CharacterPlan.CUBE_KNIGHT, 0.52f, 0.17f, 0.20f, 0.87f),  // 披风和羽冠，剑盾保留手势
    ASTRO(CharacterPlan.CUBE_ASTRO, 0.47f, 0.11f, 0.28f, 0.76f),   // 差动喷口和失重的靴子
    ARCADE(CharacterPlan.CUBE_ARCADE, 0.38f, 0.04f, 0.32f, 0.64f),  // 屏幕连着机柜，摇杆独立回摆
    CAT(CharacterPlan.CUBE_CAT, 0.64f, 0.18f, 0.17f, 0.98f),     // 尖耳和分节尾
    DINO(CharacterPlan.CUBE_DINO, 0.45f, 0.13f, 0.12f, 1.15f),    // 长尾落后于吻部
    OWL(CharacterPlan.CUBE_OWL, 0.56f, 0.23f, 0.41f, 0.38f),     // 先转颈再压翼
    CORE(CharacterPlan.CUBE_CORE, 0.39f, 0.08f, 0.08f, 1.26f);    // 外围子块沿原轨道追赶

    override fun work(pose: StackPose, beat: WorkBeat) = operate(pose, beat)

    override fun apply(pose: StackPose, frame: SceneFrame, body: CompanionBody?) =
        NativeRig.turn(pose, frame, body, 1, ordinal, gazeLead, neckLead, bankDrag, trailDrag)
}
