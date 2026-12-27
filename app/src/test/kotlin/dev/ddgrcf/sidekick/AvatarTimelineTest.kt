package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.data.*
import dev.ddgrcf.sidekick.motion.MotionContext
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.motion.growth.Activity
import dev.ddgrcf.sidekick.proto.v1.SessionTask
import dev.ddgrcf.sidekick.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AvatarTimelineTest {
    @Test fun slippingAndLandingKeepTheBodyReactionWithoutDustOrAForcedBow() {
        val controller = AgentAvatarController(preview = true, greet = false, motionSeed = 81)
        val actor = PixelStack.characters.single { it.id == "cat" }
        var now = controller.birthMs + 1_000L
        fun advance(sample: GravitySample): AvatarPhysicsOutput {
            now += 32L
            val frame = controller.timeline.frame(actor, "idle", now, 0L, MotionContext.CHAT, sample, true)
            assertFalse(controller.director.particles.any { it.kind == "dust" })
            assertFalse(controller.director.hasRunningSequence())
            return checkNotNull(frame.grip)
        }

        val side = GravitySample(tiltX = 0.7f, gravityX = 0.62f, gravityY = 0.78f)
        repeat(24) { assertEquals(4, advance(side).clingPaws) }
        val inverted = GravitySample(gravityY = -1f)
        repeat(16) { assertEquals(1, advance(inverted).clingPaws) }
        val landing = List(40) { advance(GravitySample()) }
        assertTrue(landing.any { it.state == AvatarPhysicsState.GROUNDED && it.squashMod < 0.9f })
        assertEquals(1f, landing.last().squashMod, 0f)
    }

    @Test fun activityIsIndependentOfSurfaceAndChildTasksAreDistinct() {
        val active = SessionLiveActivity(SessionActivityState.WORKING)
        val waiting = SessionLiveActivity(SessionActivityState.INPUT, running = true)
        assertEquals("working", avatarPhase(active))
        assertEquals("question", avatarPhase(waiting, compacting = true))
        assertEquals("approval", avatarPhase(waiting, approval = true))
        assertEquals("working", avatarPhase(waiting.copy(blocking = false)))
        assertEquals("thinking", avatarPhase(active.copy(phase = SessionWorkPhase.THINKING)))
        assertEquals("working", avatarPhase(active.copy(phase = SessionWorkPhase.OUTPUT)))
        assertEquals("summarizing", avatarPhase(active.copy(phase = SessionWorkPhase.COMPACTING)))
        assertEquals("interrupting", avatarPhase(active, interrupting = true, thinking = true))
        assertEquals("failed", avatarPhase(SessionLiveActivity(SessionActivityState.ERROR), children = true))
        assertEquals("disconnected", avatarPhase(active, online = false))
        assertEquals("connecting", avatarPhase(null, restore = RestoreStatus.RETRYING))
        for (state in listOf("starting", "running", "previous", "dispatched", "stopped", "completed", "failed")) {
            val tasks = SessionTasks("pi", "c", listOf(SessionTask(id = "t", state = state)))
            val parent = SessionLiveActivity(SessionActivityState.IDLE, tasks = tasks)
            assertEquals(if (state == "starting" || state == "running") "monitoring" else "idle", avatarPhase(parent))
        }
    }

    @Test fun navigationSharesPoseAndDoesNotRestartOrDelayApproval() {
        val ctrl = AgentAvatarHub.controller("test-motion", "session", greet = false)
        // 用飞行角色隔离表面切换，避免地面抓握的惯性叠加到固定的倾斜输入。
        val actor = PixelStack.characters.single { it.id == "azure_dragon" }
        val clock = ctrl.birthMs + 3000
        val tilt = GravitySample(tiltX = .42f, depth = -.3f)
        fun frame(phase: String, elapsed: Long, context: MotionContext) =
            ctrl.timeline.frame(actor, phase, clock + elapsed, 0, context, tilt, true)
        val list = frame("idle", 0, MotionContext.LIST)
        assertFalse(ctrl.director.hasRunningSequence())
        assertSame(list, frame("idle", 3, MotionContext.CHAT))
        assertTrue(list.pose.balanceX > 0f && list.pose.depth < 0f)
        val next = frame("idle", 170, MotionContext.CHAT)
        assertTrue(next.pose.animSec > list.pose.animSec)
        val wait = frame("approval", 171, MotionContext.LIST)
        assertEquals("approval", ctrl.director.activeAction)
        assertSame(wait, frame("approval", 172, MotionContext.CHAT))
        assertEquals(list.pose.balanceX, wait.pose.balanceX, .001f)
        assertFalse(ctrl.director.hasParticles())
    }

    @Test fun onlyFreshConfirmedResultsGrowAndNeverTwice() {
        val ctrl = AgentAvatarController(greet = false)
        val turn = ctrl.turn
        val call = UiPart.ToolCall("call", "read_file", "{}", "")
        val result = UiPart.ToolResult("call", "", false, false)
        val answer = listOf(UiPart.Text("OK"))
        assertNull(turn.observe(ctrl, "idle", 1, answer, true))
        assertNull(turn.observe(ctrl, "working", 2, listOf(call)))
        assertNull(turn.observe(ctrl, "approval"))
        assertNull(turn.observe(ctrl, "working", 3, listOf(result)))
        assertEquals(Activity.STUDY, turn.observe(ctrl, "idle", 4, answer, true))
        assertNull(turn.observe(ctrl, "idle", 4, answer, true))
        assertNull(turn.observe(ctrl, "working", 5, listOf(call.copy(callId = "next"))))
        assertNull(turn.observe(ctrl, "working", 6, listOf(result.copy(callId = "next"))))
        assertNull(turn.observe(ctrl, "disconnected"))
        assertNull(turn.observe(ctrl, "idle", 7, answer, true))
    }

    @Test fun doubleTapAndLongTurnUseEveryActorsFullSignatureClock() {
        for (actor in PixelStack.characters) for (automatic in listOf(false, true)) {
            val ctrl = AgentAvatarController(preview = !automatic, greet = false, motionSeed = 81)
            val director = ctrl.director
            val clip = bodyAction(actor.id, "signature")
            val duration = PixelStack.clipDurationMs(clip)
            val start = ctrl.birthMs + 15_000L
            val context = if (automatic) MotionContext.CHAT else MotionContext.INSPECTOR
            val label = "${actor.id} $context $clip"
            fun frame(ms: Long) = ctrl.timeline.frame(actor, "idle", start + ms, 0L, context, GravitySample(), false)
            frame(-50L)
            if (automatic) director.onTurnFinished(15_000L, start) else director.onDoubleTap(start)
            frame(0L)
            assertEquals(label, clip, director.activeAction)
            assertEquals(label, 2, director.particles.size)
            assertTrue(label, director.particles.all { it.signature })
            val halfway = frame(duration / 2).pose
            assertEquals(label, clip, director.activeAction)
            assertTrue(label, halfway.elapsedSec > 0f && halfway.elapsedSec < duration / 1000f)
            // 最后一毫秒与闭环边界相隔不到 12 ms，跨片段不能复用上一帧。
            frame(duration - 1)
            assertEquals(label, clip, director.activeAction)
            assertEquals(label, duration - 1, director.stepElapsedMs(start + duration - 1))
            frame(duration)
            assertNotEquals(label, clip, director.activeAction)
            assertEquals(label, 0L, director.stepElapsedMs(start + duration))
        }
    }

    @Test fun antennaSignalUsesTheSameClockAndTipAnchorsForDoubleTapAndCompletion() {
        for (slot in listOf(4, 18, 27, 49)) for (automatic in listOf(false, true)) {
            val actor = PixelStack.character(slot)
            val dir = AvatarDirector().apply { speciesId = actor.id }
            val start = 20_000L
            val label = "${actor.id} automatic=$automatic"
            assertEquals(label, "antenna_signal", PixelStack.signatureAction(actor.id))
            assertEquals(label, 1_560L, PixelStack.clipDurationMs("antenna_signal"))
            if (automatic) dir.onTurnFinished(15_000L, start) else dir.onDoubleTap(start)
            assertEquals(label, "antenna_signal", dir.resolveAndStep("idle", start))
            assertEquals(label, listOf("earL", "earR"), dir.particles.map { it.anchor })
            assertTrue(label, dir.particles.all { it.kind == "spark" && it.signature })
            assertEquals(label, "antenna_signal", dir.resolveAndStep("idle", start + 200L))
            assertFalse(label, dir.hasParticles())
            assertEquals(label, "antenna_signal", dir.resolveAndStep("idle", start + 1_559L))
            assertNotEquals(label, "antenna_signal", dir.resolveAndStep("idle", start + 1_560L))
        }
    }

    @Test fun repeatingAndChangingActorClearOnlyThePreviousSignatureHints() {
        val director = AvatarDirector()
        director.speciesId = "pet_robot"
        director.emitBurst("sweat", nowMs = 1_000L)
        val touch = director.particles.single()
        director.onDoubleTap(1_030L)
        director.onDoubleTap(1_100L)
        val hints = director.particles.filter { it.signature }
        assertEquals(2, hints.size)
        assertEquals(setOf("earL", "earR"), hints.map { it.anchor }.toSet())
        assertTrue(hints.all { it.bornMs == 1_100L })
        director.speciesId = "pet_fox"
        assertEquals(listOf(touch), director.particles)
        assertFalse(director.hasRunningSequence())
        assertEquals("idle", director.resolveAndStep("idle", 1_140L))
        director.onDoubleTap(1_150L)
        assertEquals("foxfire", director.resolveAndStep("idle", 1_150L))
        assertEquals("approval", director.resolveAndStep("approval", 1_151L))
        assertFalse(director.hasParticles())
    }
}
