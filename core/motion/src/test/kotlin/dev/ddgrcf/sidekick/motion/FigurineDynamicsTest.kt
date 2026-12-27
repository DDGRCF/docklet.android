package dev.ddgrcf.sidekick.motion

import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FigurineDynamicsTest {
    private fun direction(sign: Float) = SceneFrame(
        state = CompanionState.WAITING, turning = sign, turnBank = sign * 0.8f, turnLag = sign * 0.32f,
    )

    @Test fun eachModelKeepsItsOwnInertiaWhenTheTurnStopsDuringApproval() {
        val base = StackPose(animSec = 0.71f, mood = "approval")
        val still = direction(0f)
        val responses = mutableSetOf<StackPose>()
        for (model in FigurineDynamics.entries) {
            val id = model.name.lowercase()
            val actor = PixelStack.characters.first { it.id == id }
            val left = model.apply(base, direction(-1f))
            val right = model.apply(base, direction(1f))
            assertTrue(responses.add(right), id)
            assertTrue(right.gazeX > 0f && right.earLag < 0f, id)
            assertEquals(-left.gazeX, right.gazeX, 0.0001f, id)
            assertEquals(-left.earLag, right.earLag, 0.0001f, id)
            assertEquals(-left.earLeft, right.earRight, 0.0001f, id)

            // 锁定朝向、时钟和视线，只改变转身结束后尾、耳、翼等关节的余势。
            val frame = still.copy(turnLag = 0.35f)
            val after = base.inScene(id, frame)
            assertEquals(model.apply(base, frame), after.copy(scene = null), id)
            assertEquals(base, after.copy(scene = null, earLag = base.earLag), id)
            val neutral = PixelStack.renderFrame(actor, base.inScene(id, still)).copyOf()
            val moved = PixelStack.renderFrame(actor, after)
            assertTrue(neutral.indices.count { neutral[it] != moved[it] } > 20, id)
        }
    }

    @Test fun extraMotionPreservesGesturesAndSensorProjectionAndStopsAtRest() {
        val base = StackPose(mood = "working", pawL = 3f, reach = 1f, stride = 0.5f, stepLift = -0.2f,
            gazeX = 1.38f, neck = 0.39f, earLag = -0.98f, balanceX = 0.52f, balanceY = -0.46f, depth = 0.3f)
        val asleep = base.copy(rest = 1f)
        for (model in FigurineDynamics.entries) {
            assertSame(base, model.apply(base, direction(0f)))
            assertSame(asleep, model.apply(asleep, direction(1f)))
            val moved = model.apply(base, direction(1f))
            assertTrue(moved.gazeX in base.gazeX..1.4f && moved.neck in base.neck..0.4f)
            assertTrue(moved.earLag in -1f..base.earLag)
            assertEquals(base, moved.copy(gazeX = base.gazeX, neck = base.neck, earLag = base.earLag,
                earLeft = base.earLeft, earRight = base.earRight))
        }
    }

    @Test fun pandaLiftsOneFootEvenWhenStrideIsZero() {
        val id = "panda"
        val actor = PixelStack.characters.first { it.id == id }
        fun feet(lift: Float) = AvatarAnchors().also {
            PixelStack.renderFrame(actor, StackPose(stepLift = lift), it)
        }
        val neutral = feet(0f)
        for (side in listOf(-1f, 1f)) {
            val moving = feet(side * 0.8f)
            val lifted = if (side < 0) "footL" else "footR"
            val planted = if (side < 0) "footR" else "footL"
            assertTrue(neutral.y(lifted) - moving.y(lifted) > 0.02f, id)
            assertEquals(neutral.y(planted), moving.y(planted), 0.0001f, id)
        }
    }

    @Test fun turningPreservesTailLengthAndCarriesTheFoxFlameWithTheTip() {
        val canvas = SculptCanvas.Buffer(32).canvas
        canvas.reset(yaw = 0f, pitch = 0f)
        fun tip(angle: Float) = SculptCanvas.Vec3().also {
            SculptFur.tail(canvas, StackPose(animSec = 0.3f), 4f, 40f, -7f, 72f, 40f, 23f,
                5f, 20f, 12f, -1, -1, 0.65f, angle, end = it)
        }
        val still = tip(0f)
        for (angle in listOf(-0.4f, 0.4f)) {
            val moved = tip(angle)
            assertEquals(still.y, moved.y)
            assertEquals(hypot(still.x - 4f, still.z + 7f), hypot(moved.x - 4f, moved.z + 7f), 0.001f)
            assertTrue((moved.z - still.z) * angle > 5f)
        }
    }
}
