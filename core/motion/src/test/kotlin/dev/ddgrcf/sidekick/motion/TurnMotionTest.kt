package dev.ddgrcf.sidekick.motion

import kotlin.math.abs
import kotlin.test.*

class TurnMotionTest {
    @Test fun changingTargetBrakesBeforeReversingAndCountsBothArcs() {
        val turn = TurnMotion(Locomotion.GROUND)
        turn.reset(0L, 0f)
        turn.aim(2.9f, leisure = true)
        turn.advance(700L, 0f)
        val before = turn.angle
        val speed = turn.turning
        assertTrue(speed > 0.6f)
        turn.aim(0f, leisure = false)
        turn.advance(701L, 0f)
        assertTrue(turn.angle > before)
        assertEquals(speed, turn.turning, 0.06f)
        turn.advance(810L, 0f)
        assertTrue(turn.turning < 0f)
        turn.advance(1430L, 0f)
        assertEquals(0f, turn.angle)
        assertEquals(0f, turn.turning)
        assertTrue(turn.turnTravel > 2f * before)
        assertTrue(turn.turnLag < 0f)
        turn.advance(2900L, 0f)
        assertEquals(0f, turn.turnLag)
        assertEquals(0f, turn.turnBank)
    }

    @Test fun turnAndInterruptionAreIndependentOfRenderRate() {
        fun run(mode: Locomotion, interval: Long): TurnMotion {
            val turn = TurnMotion(mode)
            turn.reset(1000, 0f)
            turn.aim(-2.92f, true)
            for (t in 1000L until 1720L step interval) turn.advance(t, 0f)
            turn.advance(1720L, 0f)
            turn.aim(0f, false)
            for (t in 1720L until 2310L step interval) turn.advance(t, 0f)
            turn.advance(2310L, 0f)
            return turn
        }
        for (mode in Locomotion.entries) {
            val fast = run(mode, 8L)
            for (ms in listOf(33L, 112L, 250L, 900L)) {
                val slow = run(mode, ms)
                assertEquals(fast.angle, slow.angle, 0.0001f)
                assertEquals(fast.turning, slow.turning, 0.0001f)
                assertEquals(fast.turnTravel, slow.turnTravel, 0.004f)
                assertEquals(fast.turnBank, slow.turnBank, 0.004f)
                assertEquals(fast.turnLag, slow.turnLag, 0.004f)
            }
        }
    }

    @Test fun tiltOnlyPullsSecondaryJointsAndCannotRestartATurn() {
        for (actor in PixelStack.characters) for (state in CompanionState.entries) {
            val scene = CompanionScene(actor.id, 15)
            val input = SceneInput(state, balanceX = 0f)
            scene.sample(actor, 0, input)
            val atRest = scene.sample(actor, 1200, input)
            val tilt = input.copy(balanceX = 0.65f)
            val moved = scene.sample(actor, 1240, tilt)
            assertEquals(atRest.turnTravel, moved.turnTravel)
            assertEquals(atRest.facing, moved.facing)
            assertTrue(moved.turnBank > 0.15f && moved.turnLag > 0.05f, actor.id)
            assertEquals(moved, scene.sample(actor, 1240, tilt))
            val steady = scene.sample(actor, 2640, tilt)
            assertTrue(abs(steady.turnLag) < 0.001f && abs(steady.turnBank) < 0.001f)
            val back = scene.sample(actor, 100_000, input)
            assertEquals(0f, back.turnTravel)
            assertEquals(0f, back.turnLag)
            assertEquals(0f, back.turnBank)
        }
    }

    @Test fun pivotStepsRespectExistingFootworkAndAnatomy() {
        val turn = SceneFrame(turnTravel = 0.32f, turning = 0.8f, turnLag = 0.25f)
        for (actor in PixelStack.characters) {
            val id = actor.id
            val p = StackPose().inScene(id, turn)
            if (Locomotion.of(id) != Locomotion.GROUND || HiResSculpt.isCubeHead(id) || id == "spirit_deer" || actor.body.footwork == Footwork.PAWS) {
                assertEquals(0f, p.stepLift, id)
            } else {
                assertTrue(p.stepLift > 0.4f, id)
                assertTrue(StackPose().inScene(id, turn.copy(turnTravel = 1f)).stepLift < 0f, id)
            }
            for (base in listOf(StackPose(stepLift = 0.5f), StackPose(rest = 1f),
                StackPose(depth = -0.4f), StackPose(airborne = 0.8f))) {
                assertEquals(base.stepLift, base.inScene(id, turn).stepLift, id)
            }
        }
    }

    @Test fun alternatingSpeciesAndTransparentSurfacesNeverReadPreviousPixels() {
        val frames = PixelStack.characters.mapIndexed { i, actor ->
            val turn = SceneFrame(yaw = frontYaw(actor.id) + 0.43f, turning = 0.65f, turnLag = 0.28f)
            actor to StackPose(animSec = i * 0.33f).inScene(actor.id, turn)
        }
        val expected = frames.map { (actor, pose) -> PixelStack.renderFrame(actor, pose).contentHashCode() }
        for (i in frames.indices.reversed()) {
            val (actor, pose) = frames[i]
            assertEquals(expected[i], PixelStack.renderFrame(actor, pose).contentHashCode(), actor.id)
        }
    }
}
