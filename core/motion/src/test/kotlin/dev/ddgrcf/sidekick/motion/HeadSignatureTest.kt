package dev.ddgrcf.sidekick.motion

import kotlin.test.*

class HeadSignatureTest {
    @Test fun headAttachmentsFollowTheLocalClipAndReleaseAtBothEnds() {
        for (slot in RoomModels.cubeDolls) {
            val actor = PixelStack.character(slot)
            val action = actor.body.action("signature")
            val duration = PixelStack.clipDurationMs(action)
            fun sample(ms: Long) = PixelStack.pose(action, 9100L, localElapsedMs = ms)
            for (ms in listOf(0L, duration, duration + 100L)) {
                val base = sample(ms)
                assertSame(base, base.headGesture(actor.id, action), actor.id)
            }
            val base = sample(duration / 4)
            assertSame(base, base.headGesture(actor.id, "idle"), actor.id)
            val pose = base.headGesture(actor.id, action)
            assertEquals(base.mood, pose.mood, actor.id)
            assertEquals(base.pawL, pose.pawL, actor.id)
            assertEquals(base.pawR, pose.pawR, actor.id)
            assertEquals(base.airborne, pose.airborne, actor.id)
            val still = PixelStack.renderFrame(actor, base).copyOf()
            val moved = PixelStack.renderFrame(actor, pose)
            assertTrue(still.indices.count { still[it] != moved[it] } > 20, actor.id)
        }
    }

    @Test fun swimmingMovesTheSprigWithoutGroundCompression() {
        val action = CompanionBody.requireBody("head_slime").signature
        assertEquals("swim", action)
        val duration = PixelStack.clipDurationMs(action)
        var sway = 0f
        for (step in 0..24) {
            val base = PixelStack.pose(action, duration * step / 24)
            val pose = base.headGesture("head_slime", action)
            assertEquals(base.compress, pose.compress)
            assertEquals(base.squash, pose.squash)
            assertEquals(base.reach, pose.reach)
            sway = maxOf(sway, kotlin.math.abs(pose.earLag - base.earLag))
        }
        assertTrue(sway > 0.4f)
    }

    @Test fun theAntennaAndHeadphonesHaveSeparateSignatures() {
        val bot = CompanionBody.requireBody("head_bot")
        val dev = CompanionBody.requireBody("head_dev")
        assertEquals("antenna_signal", bot.signature)
        assertEquals("laser_scan", dev.signature)
        val scan = PixelStack.pose(dev.signature, PixelStack.clipDurationMs(dev.signature) / 4)
        val headphones = scan.headGesture(dev.id, dev.signature)
        assertTrue(headphones.earLeft > headphones.earRight)
        assertSame(scan, scan.headGesture(bot.id, dev.signature))
        assertSame(scan, scan.headGesture("head_panda", dev.signature))
    }
}
