package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.motion.AvatarMargins
import dev.ddgrcf.sidekick.motion.StackPose
import dev.ddgrcf.sidekick.motion.scaledMotion
import dev.ddgrcf.sidekick.ui.CompactMotionScale
import dev.ddgrcf.sidekick.ui.projectShift
import dev.ddgrcf.sidekick.ui.AvatarPhysicsOutput
import dev.ddgrcf.sidekick.ui.AvatarPhysicsState
import dev.ddgrcf.sidekick.ui.sessionOffset
import dev.ddgrcf.sidekick.ui.GravityFilter
import dev.ddgrcf.sidekick.ui.GravitySample
import dev.ddgrcf.sidekick.ui.TranslationSpring
import dev.ddgrcf.sidekick.ui.SessionMotionSampler
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarInertiaTest {
    @Test fun compactProgressLimitsActionsAndInertiaWithoutChangingTheSessionPose() {
        val original = StackPose(mood = "working", bobY = -4f, shakeX = 2f, animSec = 12f)
        val small = original.scaledMotion(CompactMotionScale)
        assertEquals(-1f, small.bobY, 0f)
        assertEquals(.5f, small.shakeX, 0f)
        assertEquals("working", small.mood)
        assertEquals(original.animSec, small.animSec, 0f)
        assertEquals(-4f, original.bobY, 0f)
        val margins = AvatarMargins(left = .2f, top = .08f, right = .04f, bottom = .12f)
        for (sign in listOf(-1f, 1f)) {
            val grip = AvatarPhysicsOutput(state = AvatarPhysicsState.CLINGING,
                offsetXdp = 9f * sign, offsetYdp = 5f * sign)
            val shift = GravitySample().sessionOffset(grip)
            val session = margins.projectShift(shift, compact = false)
            val compact = margins.projectShift(shift, compact = true)
            assertEquals(margins.horizontal(shift.x.value / 44f), session.x, 0f)
            assertEquals(session.x / 4, compact.x, 0f)
            assertEquals(session.y / 4, compact.y, 0f)
            assertTrue(abs(compact.x * 24) < 1f && abs(compact.y * 24) < 1f)
        }
    }

    @Test fun sessionBodyFollowsTiltAndBrakingWithoutRequiringGroundContact() {
        val filter = GravityFilter()
        filter.onGravityOrAccel(0f, 9.81f, 0f, false, 0L)
        for (ms in 20L..320L step 20L) filter.onGravityOrAccel(-2.5f, 9.5f, 0f, false, ms)
        val sample = filter.lastSample
        assertTrue(sample.sessionOffset(null).x.value in 2.5f..3.5f)
        val spring = TranslationSpring()
        for (ms in 0L..120L step 20L) spring.advance(6f, 0f, 0f, ms)
        fun offset() = spring.sample(GravitySample()).sessionOffset(null)
        assertTrue(offset().x.value < -2f)
        for (ms in 140L..300L step 20L) spring.advance(-6f, 0f, 0f, ms)
        assertTrue(offset().x.value > 2f)
        for (ms in 320L..1800L step 20L) spring.advance(0f, 0f, 0f, ms)
        assertEquals(0f, offset().x.value, 0.01f)
        val strong = GravitySample(tiltX = 1f, tiltY = -1f, driftX = 1f, driftY = -1f)
        assertEquals(6f, strong.sessionOffset(null).x.value, 0f)
        assertEquals(-4f, strong.sessionOffset(null).y.value, 0f)
        val grip = AvatarPhysicsOutput(state = AvatarPhysicsState.CLINGING, offsetXdp = -9f, offsetYdp = -5f)
        assertEquals(-9f, strong.sessionOffset(grip).x.value, 0f)
        assertEquals(-5f, strong.sessionOffset(grip).y.value, 0f)
    }

    @Test fun sessionSamplesIgnoreNoiseLimitFramesAndHoldTheLastAngleUntilNeutral() {
        val frames = SessionMotionSampler()
        val neutral = GravitySample()
        val tilt = GravitySample(tiltX = 0.42f)
        assertEquals(null, frames.next(GravitySample(tiltX = 0.02f), 0L))
        assertEquals(tilt, frames.next(tilt, 5L))
        assertEquals(null, frames.next(GravitySample(tiltX = 0.48f), 25L))
        assertEquals(null, frames.next(tilt.copy(jerkX = 1f), 50L))
        assertEquals(null, frames.next(tilt.copy(tiltX = 0.44f), 100L))
        val more = tilt.copy(tiltX = 0.46f)
        assertEquals(more, frames.next(more, 150L))
        assertEquals(null, frames.next(more, 3600L))
        assertEquals(neutral, frames.next(GravitySample(driftY = 0.01f), 3700L))
        assertEquals(null, frames.next(neutral, 3800L))
    }

    @Test fun naturalHoldIsNeutralAndSmallTiltsRemainDistinctFromSliding() {
        val filter = GravityFilter()
        filter.onGravityOrAccel(0f, 7f, 7f, false, 0L)
        assertEquals(0f, filter.lastSample.jerkY, 0f)
        assertEquals(0f, filter.lastSample.tiltY, 0f)
        for (ms in 20L..440L step 20L) filter.onGravityOrAccel(-2.45f, 9.47f, 0f, false, ms)
        val tilted = filter.lastSample
        assertTrue(tilted.tiltX in 0.50f..0.60f)
        assertTrue(tilted.gravityX in 0.24f..0.26f)
        assertTrue(tilted.tiltY < -0.8f)
        // 横屏后的第一帧不带入旧坐标系的冲量。
        filter.onGravityOrAccel(9.47f, 2.45f, 0f, false, 460L, 1)
        assertEquals(tilted.tiltX, filter.lastSample.tiltX, 0.01f)
        assertEquals(0f, filter.lastSample.jerkX, 0f)
        filter.onGravityOrAccel(1.2f, 0f, 9.7f, false, 1500L)
        assertEquals(0f, filter.lastSample.gravityX, 0f)
        assertEquals(1f, filter.lastSample.gravityY, 0f)
    }

    @Test fun wristTurnDecaysAndHoldingUpsideDownOnlyFiresOnce() {
        val filter = GravityFilter()
        filter.onGravityOrAccel(0f, 9.81f, 0f, false, 0L)
        assertFalse(filter.onGyro(0f, 0f, -2f, 20L))
        filter.onGravityOrAccel(0f, 9.81f, 0f, false, 40L)
        assertTrue(filter.lastSample.tiltX > 0.20f)
        filter.onGravityOrAccel(0f, 9.81f, 0f, false, 480L)
        assertEquals(0f, filter.lastSample.tiltX, 0.005f)
        filter.onGravityOrAccel(0f, -9.81f, 0f, false, 2000L)
        assertTrue(filter.checkUpsideDown(2000L))
        assertFalse(filter.checkUpsideDown(8000L))
    }

    @Test fun retreatFinishesItsStepsBeforeReturningAcrossSampleRates() {
        for (interval in listOf(5L, 10L, 20L, 40L)) {
            val spring = TranslationSpring()
            val samples = (0L..1800L step interval).associateWith { ms ->
                val acceleration = when (ms) {
                    in 1L..120L -> -6f
                    in 161L..280L -> 6f
                    else -> 0f
                }
                spring.advance(0f, 0f, acceleration, ms)
                spring.sample(GravitySample())
            }
            val retreat = samples.getValue(160L)
            val braking = samples.getValue(320L)
            assertTrue(retreat.depth in -0.3f..-0.2f)
            assertTrue(braking.depth < retreat.depth)
            assertTrue(braking.catchReach > retreat.catchReach + 0.25f)
            assertEquals(-0.72f, samples.getValue(400L).depth, 0.01f)
            assertTrue(samples.getValue(800L).depth in -0.4f..-0.3f)
            assertTrue(samples.values.all { it.depth in -0.72f..0.24f && it.catchReach in 0f..0.52f })
            assertTrue(samples.values.zipWithNext().all { (a, b) -> abs(a.depth - b.depth) <= 0.0023f * interval })
            val rest = samples.getValue(1800L)
            assertTrue(abs(rest.depth) < 0.002f && rest.catchReach < 0.004f)
        }
    }

    @Test fun lateralDriftFollowsScreenAndCannotSurviveRotationOrResume() {
        val spring = TranslationSpring()
        for (ms in 0L..100L step 20L) spring.advance(4f, -8f, 0f, ms, 1)
        val sample = spring.sample(GravitySample())
        assertTrue(sample.driftX < -0.5f && sample.driftY > 0.3f)
        assertEquals(0f, sample.depth, 0f)
        spring.advance(0f, 0f, 0f, 120L, 0)
        assertEquals(GravitySample(), spring.sample(GravitySample()))
        spring.advance(0f, 0f, -9f, 140L)
        spring.advance(0f, 0f, 0f, 900L)
        assertEquals(GravitySample(), spring.sample(GravitySample()))
    }

    @Test fun accelerometerFallbackSubtractsGravityAndIgnoresTinyMotion() {
        val filter = GravityFilter()
        for (ms in 0L..600L step 20L) {
            val x = if (ms % 40L == 0L) 0.08f else -0.08f
            filter.onGravityOrAccel(x, 9.81f, 0f, true, ms)
            filter.onRawAcceleration(x, 9.81f, 0f, ms, 0)
        }
        assertFalse(filter.translation.sample(filter.lastSample).moving)
        for (ms in 620L..740L step 20L) {
            filter.onGravityOrAccel(0f, 9.81f, -7f, true, ms)
            filter.onRawAcceleration(0f, 9.81f, -7f, ms, 0)
        }
        assertTrue(filter.translation.sample(filter.lastSample).depth in -0.3f..-0.1f)
        assertFalse(filter.onLinearShake(0f, 0f, -10f, 900L))
        assertTrue(filter.onLinearShake(10f, 0f, 0f, 940L))
    }
}
