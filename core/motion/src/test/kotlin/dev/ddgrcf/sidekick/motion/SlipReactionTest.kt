package dev.ddgrcf.sidekick.motion

import kotlin.math.abs
import kotlin.test.*

class SlipReactionTest {
    private val still = CompanionInput(CompanionState.FREE, "idle", motion = StackInteraction())
    private fun leaning(side: Float, paws: Boolean) = still.copy(motion = StackInteraction(
        tiltX = side * 0.82f, driftX = side * 0.20f,
        physicsScared = paws, clingPaws = if (paws) 4 else 0, physicsSquash = if (paws) 0.94f else 1f,
    ))

    @Test fun everyBodyHasOneDirectionalTraceAndSettles() {
        val poses = mutableSetOf<List<Float>>()
        for (actor in PixelStack.characters) {
            val id = actor.id
            val track = CompanionMotion(id, 215)
            val right = leaning(1f, actor.body.supportsGrip)
            val left = leaning(-1f, actor.body.supportsGrip)
            fun sample(at: Long, input: CompanionInput) = track.sample(actor, at, input, MotionContext.CHAT)
            sample(0, still)
            for (side in listOf(1f, -1f)) {
                val start = if (side > 0) 0L else 1200L
                val force = if (side > 0) right else left
                var traces = 0
                var last = 0f
                for (elapsed in 40L..1200L step 40L) {
                    val pose = sample(start + elapsed, force)
                    val phase = pose.slipPhase * side
                    assertTrue(phase in 0f..1f, id)
                    if (phase > 0 && last == 0f) traces++
                    if (phase > 0 && last > 0) assertTrue(phase > last, id)
                    if (elapsed == 160L) {
                        assertTrue(phase > 0.1f, id)
                        val rendered = PixelStack.renderFrame(actor, pose, AvatarResolution.LIST).copyOf()
                        val plain = PixelStack.renderFrame(actor, pose.copy(slipPhase = 0f), AvatarResolution.LIST)
                        assertTrue(rendered.indices.count { rendered[it] != plain[it] } >= 3, "未见滑痕 $id $side")
                        if (actor.body.slot >= 45) assertTrue(minOf(pose.pawL, pose.pawR) < 0.2f, id)
                    }
                    if (elapsed >= 680L) assertEquals(0f, abs(phase), id)
                    last = phase
                }
                assertEquals(1, traces, id)
            }
            val recovered = sample(2450L, still)
            assertEquals(0f, recovered.slipPhase, id)
            // 固定同一个原始姿势，排除呼吸、随机性格和自主动作造成的假差异。
            val raw = SlipReaction(actor.body.slot)
            raw.apply(StackPose(), still, 0)
            val response = raw.apply(StackPose(), leaning(1f, true), 90)
            poses += listOf(response.pawL, response.pawR, response.pawIn, response.neck, response.earLag,
                response.earLeft, response.roll, response.bobY, response.pitch, response.reach, response.compress)
            val neutral = StackPose()
            for (at in 120L..2400L step 40L) raw.apply(neutral, still, at)
            assertSame(neutral, raw.apply(neutral, still, 2440L), id)
        }
        assertEquals(54, poses.size)
    }

    @Test fun aBriefInterruptionDoesNotRetriggerASteadyTilt() {
        val reaction = SlipReaction(45)
        val lean = leaning(1f, true)
        val pose = StackPose()
        assertTrue(reaction.apply(pose, lean, 0).slipPhase > 0f)
        for ((i, action) in listOf("peek", "signature", "read").withIndex()) {
            val now = 100L + 200L * i
            assertSame(pose, reaction.apply(pose, lean.copy(action = action), now))
            assertEquals(0f, reaction.apply(pose, lean, now + 100).slipPhase)
        }
        reaction.apply(pose, still.copy(action = "peek"), 700L)
        assertTrue(reaction.apply(pose, lean, 800L).slipPhase > 0f)
    }

    @Test fun noTraceForShakingInPlaceSleepingGrippingOrCasting() {
        val reaction = SlipReaction(4)
        val start = StackPose()
        val lean = leaning(1f, true)
        val cases = listOf(still, still.copy(action = "surprised"),
            still.copy(motion = StackInteraction(tiltY = 1f, physicsSquash = 0.79f)),
            still.copy(motion = StackInteraction(tiltX = 0.26f, driftX = 0.45f)),
            lean.copy(action = "signature"), lean.copy(activity = CompanionState.SLEEPING, action = "stopped"),
            lean.copy(gesture = StackInteraction(tapProgress = 0.4f)),
            lean.copy(motion = lean.motion!!.copy(clingPaws = 2)))
        for ((i, input) in cases.withIndex()) {
            assertEquals(0f, reaction.apply(start, input, i * 50L).slipPhase)
        }
        assertTrue(reaction.apply(start, lean, 500).slipPhase > 0)
        assertSame(start, reaction.apply(start, still.copy(motion = null), 540))
        assertSame(start, reaction.apply(start, still, 2500))
    }
}
