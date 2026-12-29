package dev.ddgrcf.docklet.motion

import kotlin.math.abs
import kotlin.test.*

class WorkBeatTest {
    private val actions = listOf("working", "thinking", "read", "search", "summarizing",
        "dispatch", "monitoring", "approval", "question")

    @Test fun allBodiesRespectSensorInputTouchAndOneShotBoundaries() {
        val held = StackInteraction(lookX = 0.8f, lookY = -0.3f, gazePriority = 1f)
        for (actor in PixelStack.characters) {
            for (action in actions) {
                val p = PixelStack.pose(action, 600L, character = actor, interaction = held)
                val label = "${actor.id} $action"
                assertEquals(1f, p.taskWeight, label)
                assertTrue(p.taskPulse in 0f..1f && p.taskScan == 0f, label)
                assertTrue(p.gazeX > 1f, label)
                assertEquals(0f, p.airborne, label)
                val tilted = PixelStack.sessionProjection(actor, p, StackInteraction(tiltX = -0.65f))
                assertTrue(tilted.balanceX < -0.25f && tilted.yaw != p.yaw, label)
                if (!PixelStack.isLoopingAction(action)) {
                    for (t in listOf(0L, PixelStack.clipDurationMs(action))) {
                        val edge = PixelStack.pose(action, t, character = actor)
                        assertEquals(0f, edge.taskWeight, label)
                        assertEquals(0f, edge.taskPulse, label)
                        assertEquals(0f, edge.reach, label)
                    }
                }
            }
            for (action in listOf("idle", "stopped", "disconnected", "wave", actor.body.signature)) {
                assertEquals(0f, PixelStack.pose(action, 400, character = actor).taskWeight, actor.id)
            }
        }
    }

    @Test fun onlyDollsHaveKeyboardTargetsAndMarksInEveryView() {
        for (actor in PixelStack.characters) {
            val doll = actor.body.slot in 0..8
            for (reduced in listOf(false, true)) {
                for (action in listOf("working", "summarizing")) {
                    val track = MotionTrack(3)
                    for (t in 0L..3200L step 80L) {
                        val frame = track.sample(actor, action, t, reduced = reduced)
                        assertEquals(doll, frame.laptop, actor.id)
                        assertEquals(if (doll) 1f else 0f, frame.keyboard, actor.id)
                        assertEquals(doll && action == "working", frame.badge == "keys", actor.id)
                        if (actor.body.slot in 36..44) {
                            assertEquals(0f, frame.pawL, actor.id)
                            assertEquals(0f, frame.pawR, actor.id)
                        }
                    }
                }
            }
            val pose = PixelStack.pose("working", 500, character = actor)
            val grip = PixelStack.sessionProjection(actor, pose, StackInteraction(clingPaws = 1))
            assertFalse(grip.laptop)
            assertEquals(0f, grip.keyboard)
            assertNull(grip.badge)
        }
        val anonymous = PixelStack.pose("working", 500)
        assertFalse(anonymous.laptop)
        assertEquals(0f, anonymous.pawL + anonymous.pawR)
        assertNull(anonymous.badge)
    }

    @Test fun burstsReleaseTheirKeysAndReadingReturnsToTheNextLine() {
        fun beat(action: String, t: Float) =
            WorkBeat.sample(action, t, 0f, 1f, StackInteraction())!!
        val sequence = (0..56).map { beat("working", it * 0.05f) }
        assertTrue(sequence.count { it.keyStroke() > 0.7f } >= 5)
        assertTrue(sequence.count { it.keyStroke() < -0.7f } >= 5)
        assertTrue(sequence.takeLast(9).all { it.keyStroke() == 0f && it.elevation > -0.20f })
        assertTrue(beat("read", 0f).scan < -0.8f)
        assertTrue(beat("read", 1.15f).scan > 0.8f)
        assertTrue(beat("read", 1.46f).scan < -0.8f)
        assertTrue(beat("thinking", 0.6f).elevation > beat("approval", 0.6f).elevation)
    }

    @Test fun dollsAlternateContactCloseTheNotebookAndRespondToGripImmediately() {
        for (slot in 0..8) {
            val actor = PixelStack.character(slot)
            val track = CompanionMotion(actor.id, 121)
            val work = CompanionInput(CompanionState.WORKING, "working")
            fun sample(t: Long, input: CompanionInput = work) = track.sample(actor, t, input, MotionContext.CHAT)
            val poses = (0L..5000L step 40L).map { sample(it) }
            assertTrue(poses.all { it.keyboard == 1f })
            assertTrue(poses.any { it.pawL > 1.1f && it.pawR < 0.56f }, actor.id)
            assertTrue(poses.any { it.pawR > 1.1f && it.pawL < 0.56f }, actor.id)
            val wait = CompanionInput(CompanionState.WAITING, "approval")
            val closing = sample(5040, wait)
            assertEquals(CompanionState.WAITING, closing.scene?.state)
            assertTrue(closing.keyboard > 0f && closing.keyboard < 1f)
            assertEquals(0f, sample(5360, wait).keyboard)
            sample(5440)
            val grip = sample(5840, work.copy(motion = StackInteraction(clingPaws = 1)))
            assertEquals(0f, grip.keyboard)
            assertTrue(grip.pawL > 5f && grip.pawR > 5f)
        }
    }

    @Test fun petsKeepASupportingPawThroughSpringsAndTaskSwitches() {
        for (slot in 45..53) {
            val actor = PixelStack.character(slot)
            val motion = CompanionMotion(actor.id, 172)
            var t = 0L
            for (action in actions) {
                val activity = when (action) {
                    "question", "approval" -> CompanionState.WAITING
                    "monitoring" -> CompanionState.WATCHING
                    else -> CompanionState.WORKING
                }
                repeat(54) {
                    val p = motion.sample(actor, t, CompanionInput(activity, action), MotionContext.CHAT)
                    if (p.taskWeight == 1f) assertEquals(0f, minOf(p.pawL, p.pawR), "${actor.id} $action $t")
                    assertEquals(0f, p.keyboard)
                    t += 32L
                }
            }
        }
    }

    @Test fun orbitRateChangesDoNotDependOnSamplingFrequency() {
        val dragon = PixelStack.character(12)
        fun measure(step: Long): Float {
            val motion = MotionTrack(6)
            for (t in 0L until 2500L step step) {
                val action = when {
                    t < 500L -> "idle"
                    t < 1500L -> "working"
                    else -> "idle"
                }
                motion.sample(dragon, action, t)
            }
            return motion.sample(dragon, "idle", 2500L).orbitSec
        }
        assertTrue(abs(measure(20L) - measure(250L)) < 0.002f)
    }
}
