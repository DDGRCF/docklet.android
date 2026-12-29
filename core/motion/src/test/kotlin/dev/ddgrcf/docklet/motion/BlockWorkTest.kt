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

    @Test fun mechanicalHandsApproachTheirOwnControlsAndReleaseToWait() {
        for (slot in listOf(18, 21)) {
            val actor = PixelStack.character(slot)
            fun rig(action: String): FloatArray {
                val p = work(slot, action, 0.57f)
                val limb = Limb()
                limb.prepare(actor, p, slot - 18, HeadRig())
                limb.data[37] = p.taskWeight
                NativeRig.solve(14, limb.data)
                return limb.data
            }
            val busy = rig("working")
            val released = rig("approval")
            for (start in listOf(48, 64)) {
                val x = abs(busy[start + 6])
                assertTrue(x in 18f..25f && x < abs(released[start + 6]), "slot $slot at $start, x=$x")
                assertTrue(busy[start + 8] > if (slot == 18) 32f else 28f)
            }
        }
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
