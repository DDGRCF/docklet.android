package dev.ddgrcf.docklet.motion

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CreatureWorkTest {
    @Test fun workingDragonsHoldTheirTargetWhileTheSpineStillMoves() {
        // 沿用工作动作检查的采样条件，每个方向均在画幅的 12% 以内。
        for (slot in 9..12) {
            val actor = PixelStack.character(slot)
            val motion = CompanionMotion(actor.id, slot * 443 + 17)
            val input = CompanionInput(CompanionState.WORKING, "working", motion = StackInteraction())
            val anchors = AvatarAnchors()
            val frames = mutableListOf<Pair<Float, Float>>()
            for (t in 0L..1600L step 20L) {
                val pose = motion.sample(actor, t, input, MotionContext.CHAT)
                if (t < 400L || t % 100L != 0L) continue
                PixelStack.renderFrame(actor, pose, anchors)
                frames += anchors.x("head") to anchors.y("head")
            }
            val dx = frames.maxOf { it.first } - frames.minOf { it.first }
            val dy = frames.maxOf { it.second } - frames.minOf { it.second }
            assertTrue(dx < 0.12f && dy < 0.12f && dx + dy > 0.002f, "${actor.id} $dx $dy")
        }
    }

    @Test fun animalSupportAndWatchingDoNotInheritKeyboardStrokes() {
        for (slot in 9..17) {
            val actor = PixelStack.character(slot)
            for (t in 0L..3000L step 60L) {
                val watching = PixelStack.pose("monitoring", t, character = actor)
                assertEquals(0f, watching.pawL, actor.id)
                assertEquals(0f, watching.pawR, actor.id)
                val active = PixelStack.pose("working", t, character = actor)
                assertEquals(0f, active.airborne, actor.id)
                if (slot == 15) assertEquals(0f, active.pawL + active.pawR)
                if (slot == 16) assertEquals(0f, minOf(active.pawL, active.pawR))
            }
        }
    }

    @Test fun readingAndListeningUseLocalJointsAndYieldAttentionToTouch() {
        fun pose(slot: Int, action: String, input: StackInteraction = StackInteraction()) =
            PixelStack.pose(action, 900L, interaction = input, character = PixelStack.character(slot))
        val read = pose(13, "read")
        assertTrue(read.yaw > pose(13, "approval").yaw + 0.4f)
        val deer = pose(15, "question")
        assertTrue(deer.earLeft > pose(15, "approval").earLeft + 0.3f)
        assertTrue(deer.neck < 0f)
        assertTrue(pose(17, "read").pawL + pose(17, "read").pawR > 1f)
        for (slot in 9..17) {
            val touched = pose(slot, "read", StackInteraction(gazePriority = 1f, lookX = 0.8f))
            assertEquals(0f, touched.reach, "slot $slot")
            assertTrue(touched.gazeX > 0.9f, "slot $slot")
        }
    }
}
