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

    @Test fun orbitRateChangesDoNotDependOnSamplingFrequency() {
        val flyer = PixelStack.character(25)
        fun measure(step: Long): Float {
            val motion = MotionTrack(6)
            for (t in 0L until 2500L step step) {
                val action = when {
                    t < 500L -> "idle"
                    t < 1500L -> "working"
                    else -> "idle"
                }
                motion.sample(flyer, action, t)
            }
            return motion.sample(flyer, "idle", 2500L).orbitSec
        }
        assertTrue(abs(measure(20L) - measure(250L)) < 0.002f)
    }
}
