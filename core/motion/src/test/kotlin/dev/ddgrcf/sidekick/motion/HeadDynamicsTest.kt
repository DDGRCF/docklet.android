package dev.ddgrcf.sidekick.motion

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class HeadDynamicsTest {
    private fun turn(direction: Float) = SceneFrame(
        state = CompanionState.WAITING, turning = direction,
        turnBank = direction * 0.8f, turnLag = direction * 0.32f,
    )

    @Test fun eachHeadLeadsWithItsEyesAndLeavesInertiaInItsOwnAttachments() {
        val neutral = StackPose(animSec = 0.65f)
        val responses = mutableSetOf<StackPose>()
        for (head in HeadDynamics.entries) {
            val id = "head_" + head.name.lowercase()
            val actor = PixelStack.characters.first { it.id == id }
            val right = neutral.inScene(id, turn(1f))
            val left = neutral.inScene(id, turn(-1f))
            assertEquals(head.apply(neutral, turn(1f)), right.copy(scene = null), id)
            assertTrue(responses.add(right), id)
            assertTrue(right.gazeX > 0f && right.neck > 0f && right.earLag < 0f, id)
            assertEquals(-left.gazeX, right.gazeX, 0.0001f, id)
            assertEquals(-left.earLag, right.earLag, 0.0001f, id)
            assertEquals(left.earLeft, right.earRight, 0.0001f, id)

            // 固定视线、朝向和时钟。只允许停止转动后残留的关节惯性改变像素。
            val still = turn(0f)
            val pixels = PixelStack.renderFrame(actor, neutral.inScene(id, still)).copyOf()
            val trailing = neutral.inScene(id, still.copy(turnLag = 0.4f))
            assertEquals(neutral.gazeX, trailing.gazeX, id)
            assertEquals(neutral.neck, trailing.neck, id)
            val moved = PixelStack.renderFrame(actor, trailing)
            assertTrue(pixels.indices.count { pixels[it] != moved[it] } > 20, id)
        }
    }

    @Test fun eyePodsAndEarCupsTiltIndependentlyDuringApproval() {
        for ((id, part) in listOf("head_frog" to "eye", "head_dev" to "ear", "head_panda" to "ear")) {
            val actor = PixelStack.characters.first { it.id == id }
            fun difference(direction: Float): Float {
                val markers = AvatarAnchors()
                val frame = turn(direction).copy(turning = 0f)
                PixelStack.renderFrame(actor, StackPose().inScene(id, frame), markers)
                return markers.y(part + "R") - markers.y(part + "L")
            }
            assertTrue(difference(1f) > difference(-1f) + 0.01f, id)
        }
    }

    @Test fun idleAndSleepingPreserveTheInputAndActiveJointsRespectTheirLimits() {
        val base = StackPose(mood = "approval", balanceX = 0.47f, balanceY = -0.68f,
            gazeX = 1.37f, neck = 0.39f, earLag = -0.95f, earLeft = 0.91f, earRight = -0.98f)
        val asleep = base.copy(rest = 1f)
        for (head in HeadDynamics.entries) {
            assertSame(base, head.apply(base, turn(0f)))
            assertSame(asleep, head.apply(asleep, turn(1f)))
            val moved = head.apply(base, turn(1f))
            assertTrue(moved.gazeX in base.gazeX..1.4f && moved.neck in base.neck..0.4f)
            assertTrue(moved.earLeft in -1f..1f && moved.earRight in -1f..1f && moved.earLag in -1f..1f)
            assertEquals(base, moved.copy(gazeX = base.gazeX, neck = base.neck, earLag = base.earLag,
                earLeft = base.earLeft, earRight = base.earRight))
        }
    }
}
