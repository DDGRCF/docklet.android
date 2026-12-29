package dev.ddgrcf.docklet.motion

import dev.ddgrcf.docklet.motion.behavior.Feeling

/** 宿主只提交当前任务、已选动作、交互和可选体感。空体感表示未监听，零值表示正在平持。 */
data class CompanionInput(
    val activity: CompanionState,
    val action: String,
    val gesture: StackInteraction = StackInteraction(),
    val motion: StackInteraction? = null,
    val feeling: Feeling = Feeling.CALM,
    val offsetMs: Long = 0L,
    val localMs: Long? = null,
) {
    // 主任务优先。仅空闲时允许作息、触摸、手势或抓边接管自主动作。
    val state = when {
        activity != CompanionState.FREE -> activity
        action == "stopped" || action == "sleep_yawn" -> CompanionState.SLEEPING
        action != "idle" || (motion?.clingPaws ?: 0) != 0 || gesture.dizzy || gesture.tapProgress > 0f ||
            gesture.sendProgress > 0f || gesture.enterProgress < 1f || gesture.typingEnergy > 0f ||
            gesture.surprised || gesture.gazePriority > 0.05f -> CompanionState.ENGAGED
        else -> CompanionState.FREE
    }
}

/** 按会话和形象隔离可变状态。取样完成后只传递不可变姿势，绘制器无需访问宿主。 */
class CompanionMotion(id: String, seed: Int, private val originMs: Long = 0L) {
    private val body = CompanionBody.requireBody(id)
    private val scene = CompanionScene(id, seed)
    private val track = MotionTrack(seed xor 0x4d4f5645)
    private val slip = SlipReaction(body.slot)
    private val continuity = MotionContinuity(body)

    fun sample(actor: PixelCharacter, nowMs: Long, input: CompanionInput, context: MotionContext): StackPose {
        require(actor.body === body) { "伙伴已更换，需重建动作时间线" }
        track.feeling = input.feeling
        val inspector = context == MotionContext.INSPECTOR
        val force = input.motion
        val base = track.sample(
            actor, input.action, (nowMs - originMs).coerceAtLeast(0L),
            if (inspector && force != null) force else input.gesture,
            input.offsetMs, input.localMs, context = context,
        )
        val projected = if (inspector) base else PixelStack.sessionProjection(actor, base, force ?: input.gesture)
        val cues = SceneInput(input.state, input.feeling, if (force == null) null else projected.balanceX)
        val frame = scene.sample(actor, nowMs, cues)
        val goal = slip.apply(body.compose(projected, frame), input, nowMs)
        return continuity.step(goal, nowMs)
    }
}
