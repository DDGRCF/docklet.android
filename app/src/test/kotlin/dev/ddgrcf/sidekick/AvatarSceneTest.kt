package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.motion.*
import dev.ddgrcf.sidekick.motion.behavior.Feeling
import dev.ddgrcf.sidekick.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AvatarSceneTest {
    @Test fun waitingAndActivityOverrideLeisure() {
        fun sample(phase: String, action: String = "idle", typed: Float = 0f, gripping: Boolean = false) =
            sceneInput(phase, action, StackInteraction(typingEnergy = typed), Feeling.CALM,
                motion = if (gripping) StackInteraction(clingPaws = 1) else null)
        for ((state, phases) in mapOf(
            CompanionState.WORKING to listOf("working", "thinking", "summarizing"),
            CompanionState.WAITING to listOf("approval", "question"),
            CompanionState.WATCHING to listOf("monitoring"),
            CompanionState.UNAVAILABLE to listOf("failed", "disconnected", "connecting", "interrupting"),
        )) for (phase in phases) {
            val cues = sample(phase, "stopped", 1f)
            assertEquals(state, cues.state)
        }
        assertEquals(CompanionState.SLEEPING, sample("idle", "stopped").state)
        assertEquals(CompanionState.ENGAGED, sample("idle", typed = 1f).state)
        assertEquals(CompanionState.ENGAGED, sample("idle", gripping = true).state)
        assertEquals(CompanionState.ENGAGED, sample("idle", "wave").state)
        assertEquals(CompanionState.FREE, sample("idle").state)
    }

    @Test fun motionFeedsSecondaryJointsWithoutMovingFeetOrChangingApproval() {
        val ctrl = AgentAvatarController(greet = false, motionSeed = 19)
        val actor = PixelStack.character(14)
        val start = ctrl.birthMs + 2000
        fun frame(ms: Long, tilt: Float, enabled: Boolean = true) = ctrl.timeline.frame(
            actor, "approval", start + ms, 0L, MotionContext.CHAT, GravitySample(tiltX = tilt), enabled,
        ).pose.scene!!
        frame(0, 0f)
        val bank = frame(60, 0.7f)
        assertEquals(CompanionState.WAITING, bank.state)
        assertTrue(bank.turnBank > 0f && bank.turnLag > 0f)
        assertEquals(0f, bank.turnTravel, 0f)
        val off = frame(120, 0f, false)
        assertTrue(off.turnBank in 0f..bank.turnBank)
        assertTrue(frame(180, -0.5f).turnBank in 0f..off.turnBank)
        assertEquals(0f, frame(5000, -0.5f).turnLag, 0f)
    }

    @Test fun sceneProgressSurvivesNavigationAndStopsOnTheSameApprovalFrame() {
        val ctrl = AgentAvatarController(greet = false)
        val actor = PixelStack.character(15)
        val start = ctrl.birthMs + 2000
        val motion = GravitySample(tiltX = 0.38f)
        fun frame(ms: Long, context: MotionContext, phase: String = "idle") =
            ctrl.timeline.frame(actor, phase, start + ms, 0, context, motion, true)
        frame(0, MotionContext.LIST)
        val last = frame(1200, MotionContext.LIST)
        assertEquals(CompanionState.FREE, last.pose.scene!!.state)
        assertTrue(last.pose.scene!!.intensity > 0.9f)
        assertSame(last, frame(1204, MotionContext.CHAT))
        val next = frame(1210, MotionContext.CHAT, "approval")
        assertEquals(CompanionState.WAITING, next.pose.scene!!.state)
        assertEquals(SceneAction.NONE, next.pose.scene!!.action)
        assertTrue(next.pose.balanceX > 0f)
        assertEquals(0f, frame(1800, MotionContext.LIST).pose.scene!!.seconds, 0f)
    }
}
