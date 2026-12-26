package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.ui.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class AvatarResponseTest {
    private val tilt = GravitySample(tiltX = 0.48f, tiltY = -0.37f, gravityX = 0.24f,
        gravityY = 0.96f, driftX = 0.2f, driftY = 0.18f, depth = -0.36f, catchReach = 0.21f)

    @Test fun samePhoneDifferentPartnersAndNoNoiseAtRest() {
        val samples = (0..35).map { seed ->
            val reaction = AvatarResponse(seed)
            val still = GravitySample()
            assertEquals(still, reaction.sample(still, 0))
            val start = reaction.sample(tilt, 40)
            assertSame(start, reaction.sample(tilt, 40))
            assertEquals(tilt.gravityX, start.gravityX)
            assertEquals(tilt.gravityY, start.gravityY)
            assertTrue(start.tiltX > 0 && start.tiltY < 0 && start.driftX > 0 && start.depth < 0)
            val x = reaction.liveOffset(tilt, start, null).x.value
            assertTrue(x in 1f..6f)
            for (time in 80L..1200L step 40) reaction.sample(tilt, time)
            val held = reaction.sample(tilt, 1240)
            assertEquals(tilt.depth, held.depth)
            assertEquals(held, reaction.sample(tilt, 1280))
            val release = reaction.sample(still, 1320)
            assertTrue(release.tiltX in 0f..held.tiltX)
            for (time in 1360L..2400L step 40) reaction.sample(still, time)
            assertEquals(still, reaction.sample(still, 2440))
            listOf(start.tiltX, x, held.tiltY, release.tiltX / held.tiltX)
        }
        for (i in 0..3) assertTrue(samples.map { it[i] }.distinct().size > 30)
    }

    @Test fun frameRateDoesNotChangeTheResponseOrReplayOldMotion() {
        fun run(step: Long): GravitySample {
            val reaction = AvatarResponse(105)
            reaction.sample(GravitySample(), 0)
            for (i in step..120L step step) reaction.sample(tilt, i)
            val sample = reaction.sample(tilt, 120)
            assertEquals(GravitySample(), reaction.sample(GravitySample(), 1000))
            reaction.reset()
            assertEquals(AvatarResponse(105).sample(tilt, 1234), reaction.sample(tilt, 1234))
            return sample
        }
        val fast = run(10)
        val slow = run(60)
        assertTrue(abs(fast.tiltX - slow.tiltX) < 0.001f)
        assertTrue(abs(fast.catchReach - slow.catchReach) < 0.001f)
    }
}
