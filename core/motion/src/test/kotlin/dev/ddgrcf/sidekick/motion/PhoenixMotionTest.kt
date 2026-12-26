package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.growth.Growth
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PhoenixMotionTest {
    private val bird = PixelStack.characters.first { it.id == "phoenix" }
    private val young = bird.form

    @Test fun reusingTheCanvasAcrossAgesAndViewsDoesNotLeakFeathers() {
        val glide = StackPose(animSec = 2f, scene = SceneFrame(SceneAction.GLIDE, 1f, yaw = 1.35f))
        val expected = PixelStack.renderFrame(bird, glide).copyOf()
        val mature = bird.copy(growth = Growth(7, tasks = 120, ageDays = 90, studies = 90, trainings = 30))
        val turn = SceneFrame(SceneAction.BANK, 1f, yaw = 2.9f, turning = -0.9f, turnLag = -0.4f)
        val other = PixelStack.renderFrame(mature, StackPose(animSec = 0.59f, scene = turn))
        assertTrue(!expected.contentEquals(other))
        assertContentEquals(expected, PixelStack.renderFrame(bird, glide))
    }

    @Test fun bonesKeepTheirLengthsAndCannotReverseWhenInputsOverlap() {
        val mature = Growth(7, tasks = 120, ageDays = 90, studies = 90, trainings = 30).form
        for (form in listOf(young, mature)) for (step in 0..60) {
            val turn = (step % 3) - 1f
            val pose = StackPose(
                animSec = step * 0.05f, pawR = 4f, balanceY = -turn, balanceX = turn,
                depth = if (step % 2 == 0) -1f else 0f, reach = step % 4 / 3f,
                rest = if (step > 45) 1f else 0f,
                scene = SceneFrame(turning = turn),
            )
            val flight = PhoenixMotion(pose, form)
            for (s in listOf(-1f, 1f)) {
                val wing = flight.Wing(s)
                assertEquals(27f + 3f * form.strength, (wing.elbow - wing.shoulder).len(), 0.001f)
                assertEquals(31f + 4f * form.reach, (wing.wrist - wing.elbow).len(), 0.001f)
                assertEquals(22f, (wing.finger - wing.wrist).len(), 0.001f)
                assertTrue(wing.fore - wing.upper in -0.681f..1.601f)
                assertTrue(wing.hand - wing.fore in -0.421f..1.261f)
                assertTrue(s * (wing.wrist.x - wing.elbow.x) > 0f)
            }
        }
    }

    @Test fun downstrokeSweepsForwardAndUpstrokeFoldsWithOppositeTwist() {
        fun right(t: Float) = PhoenixMotion(StackPose(animSec = t), young).Wing(1f)
        val down = right(0.16f)
        val up = right(0.59f)
        assertTrue(down.wrist.z > up.wrist.z + 5f)
        assertTrue(down.fold < 0.05f && up.fold > 0.9f)
        assertTrue(down.twist > 0.2f && up.twist < -0.2f)
        assertTrue(abs(right(1.8f).wrist.z - right(2.1f).wrist.z) < 1f)
    }

    @Test fun bankNarrowsInnerWingAndLeavesTailLagAfterTheWingsLevel() {
        fun glide(bank: Float, lag: Float) = PhoenixMotion(StackPose(
            animSec = 2f, scene = SceneFrame(SceneAction.GLIDE, 1f, turnBank = bank, turnLag = lag),
        ), young)
        for (s in listOf(-1f, 1f)) {
            val banked = glide(s, 0.4f * s)
            val inner = banked.Wing(-s)
            val outer = banked.Wing(s)
            assertTrue(inner.fold > outer.fold + 0.3f)
            assertTrue(inner.wrist.y > outer.wrist.y)
            assertTrue(outer.primaryTip(1f).z > inner.primaryTip(1f).z + 5f)
            val lagged = glide(0f, 0.25f * s)
            val level = glide(0f, 0f)
            assertEquals(level.Wing(s).wrist.y, lagged.Wing(s).wrist.y, 0.001f)
            assertEquals(0f, lagged.rudder(0f), 0.001f)
            assertTrue(s * lagged.rudder(1f) > s * lagged.rudder(0.5f) + 0.2f)
            assertEquals(0f, level.rudder(1f), 0.001f)
        }
    }

    @Test fun interruptedGlideRestoresPowerWithoutRestartingTheWingbeat() {
        val pose = StackPose(animSec = 0.16f)
        fun flight(weight: Float) = PhoenixMotion(pose.copy(scene = SceneFrame(SceneAction.GLIDE, weight)), young)
        val cruise = flight(1f)
        val transition = flight(0.5f)
        val active = flight(0f)
        assertEquals(active.phase, transition.phase)
        assertEquals(active.phase, cruise.phase)
        assertTrue(cruise.power < transition.power && transition.power < active.power)
        assertEquals(0f, PhoenixMotion(pose.copy(rest = 1f), young).power)
    }
}
