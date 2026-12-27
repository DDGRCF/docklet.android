package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.motion.CompanionMotion
import dev.ddgrcf.sidekick.motion.MotionContext
import dev.ddgrcf.sidekick.motion.PixelCharacter
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.motion.StackInteraction
import dev.ddgrcf.sidekick.motion.StackPose

/** 每个会话仅在主线程推进一次动作、关节、重力和粒子。界面拿到的帧不再修改。 */
internal class AvatarTimeline(private val owner: AgentAvatarController) {
    data class Frame(
        val pose: StackPose, val grip: AvatarPhysicsOutput? = null,
        val motion: GravitySample = AvatarSensorHub.neutral,
    )

    private lateinit var engine: CompanionMotion
    var last: Frame? = null
        private set
    private var actorId = ""
    private var phase = ""
    private var at = -1L
    private var revision = -1
    private var listening = false
    private var readers = 0
    val observed get() = readers > 0

    fun attach() { readers++ }
    fun detach() { readers-- }

    fun frame(
        actor: PixelCharacter, base: String, now: Long, offset: Long, context: MotionContext,
        gravity: GravitySample, sensorEnabled: Boolean,
    ): Frame {
        val director = owner.director
        if (actorId != actor.id) {
            actorId = actor.id
            engine = CompanionMotion(actor.id, owner.motionSeed xor actor.id.hashCode(), owner.birthMs)
            owner.response.reset()
            last = null
        }
        last?.let {
            if (now < at || (now - at < 12 && phase == base && revision == owner.wakeTick && listening == sensorEnabled)) return it
        }
        if (listening && !sensorEnabled) owner.response.reset()
        listening = sensorEnabled
        val motion = if (sensorEnabled) owner.response.sample(gravity, now) else AvatarSensorHub.neutral
        val action = director.resolveAndStep(base, now, gravityX = motion.gravityX, gravityY = motion.gravityY)
        val effects = director.permitsEffects(base)
        val sleeping = action == "stopped" || action == "sleep_yawn"
        val grip = sensorEnabled && context != MotionContext.INSPECTOR && effects && !sleeping && supportsGrip(actor.id)
        val physics = if (grip) stepPhysics(motion, now) else null
        if (context == MotionContext.CHAT && effects) {
            owner.chatGaze.advance(now, base, director.hasRunningSequence() || sleeping, last?.pose?.animSec ?: 0f)
        } else {
            owner.chatGaze.clear()
        }
        val input = if (effects) owner.sample(now) else StackInteraction()
        val cues = sceneInput(
            base, action, input, director.mind.feeling(now),
            motion = if (sensorEnabled) motion.applyTo(input, physics) else null,
            offsetMs = offset, localMs = director.takeIf { it.hasRunningSequence() }?.stepElapsedMs(now),
        )
        val composed = engine.sample(actor, now, cues, context)
        at = now
        phase = base
        revision = owner.wakeTick
        return Frame(composed, physics, motion).also { last = it }
    }

    private fun stepPhysics(g: GravitySample, now: Long): AvatarPhysicsOutput {
        val director = owner.director
        return owner.physics.step(
            g.gravityX, g.gravityY, g.tiltX, g.jerkX, g.jerkY, now,
            onSlideDust = { director.emitBurst("dust", 3, now) },
            onClingStart = {
                director.emitBurst("exclaim", 1, now)
                director.emitBurst("sweat", 1, now)
            },
            onStruggle = { director.emitBurst("sweat", 1, now) },
            onLand = {
                director.emitBurst("dust", 5, now)
                director.enqueue(
                    listOf(AvatarReactionStep("bow", PixelStack.clipDurationMs("bow"))),
                    priority = AvatarPriority.EVENT - 1, nowMs = now,
                )
            },
        )
    }
}
