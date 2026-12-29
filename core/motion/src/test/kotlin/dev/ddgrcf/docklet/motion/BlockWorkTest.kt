package dev.ddgrcf.docklet.motion

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BlockWorkTest {
    private fun work(slot: Int, action: String, time: Float, input: StackInteraction = StackInteraction()): StackPose {
        val beat = checkNotNull(WorkBeat.sample(action, time, 0.25f, 1f, input))
        return beat.pose(PixelStack.character(slot).body, StackPose(mood = action))
    }

    @Test fun arcadeAlternatesButtonsAndPausesWhileTheKnightKeepsTheSwordStill() {
        val taps = (0..48).map { work(22, "working", it * 0.05f) }
        assertTrue(taps.any { it.pawL > 3f })
        assertTrue(taps.any { it.pawR > 3f })
        assertTrue(taps.all { it.pawL * it.pawR == 0f })
        assertEquals(0f, taps.last().pawL + taps.last().pawR)
        assertEquals(work(20, "working", 0.48f).pawR, work(20, "working", 1.08f).pawR)
        assertTrue(work(20, "approval", 1f).pawL > work(20, "working", 1f).pawL)
    }

    @Test fun robotsUseTheirSensorsAndKeepTheirHandsOffTheCasing() {
        for (slot in listOf(18, 21, 23, 24)) {
            val actor = PixelStack.character(slot)
            for (t in 0..57) {
                val p = work(slot, "working", t * 0.05f)
                assertEquals(0f, p.pawIn)
                if (slot != 21) assertEquals(0f, p.pawL + p.pawR)
                if (slot == 18 || slot == 21) {
                    val limb = Limb()
                    limb.prepare(actor, p, slot - 18, HeadRig())
                    limb.data[37] = p.taskWeight
                    NativeRig.solve(14, limb.data)
                    for (start in listOf(48, 64)) {
                        assertTrue(abs(limb.data[start + 6]) > 34f, actor.id)
                        assertTrue(limb.data[start + 8] < 25f, actor.id)
                    }
                }
            }
        }
        val charge = (0..57).map { work(18, "working", it * 0.05f).taskPulse }
        assertEquals(1, charge.zipWithNext().count { (a, b) -> a < 0.5f && b >= 0.5f })
        assertTrue(charge.slice(47..56).all { it == 0f })
        assertEquals(0f, work(18, "working", 2.85f).taskPulse)
        val think = work(18, "thinking", 0.45f)
        assertTrue(think.pawR > 4f && think.pawIn > 0f && think.pawL == 0f)
        val send = work(18, "dispatch", 0.4f)
        assertTrue(send.pawR > 2f && send.reach > 0.5f && send.pawL == 0f)
        val ask = work(18, "approval", 0.6f)
        assertTrue(ask.pawL > 2f && ask.pawL == ask.pawR && ask.pawIn == 0f)
        assertTrue(work(21, "working", 0.2f).pawL > work(21, "working", 2.1f).pawL)
    }

    @Test fun listeningAndReadingUseLocalPartsWithoutStealingTouchGaze() {
        for (slot in 27..33) {
            val ask = work(slot, "question", 0.6f)
            val wait = work(slot, "approval", 0.6f)
            assertTrue(abs(ask.earLeft - ask.earRight) > 0.55f, "slot $slot")
            assertEquals(wait.earLeft, wait.earRight, "slot $slot")
        }
        val touch = StackInteraction(gazePriority = 1f)
        for (slot in 18..35) {
            val read = work(slot, "read", 0.2f)
            val directed = work(slot, "read", 0.2f, touch)
            assertTrue(read.gazeX < -0.5f, "slot $slot")
            assertEquals(0f, directed.gazeX, "slot $slot")
            assertEquals(0f, directed.neck, "slot $slot")
        }
        assertTrue(work(34, "working", 0.35f).compress > 0f)
        assertTrue(work(35, "approval", 0.4f).reach > work(35, "working", 0.4f).reach)
    }
}
