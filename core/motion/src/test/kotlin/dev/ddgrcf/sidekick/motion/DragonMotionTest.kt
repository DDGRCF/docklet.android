package dev.ddgrcf.sidekick.motion

import kotlin.math.*
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DragonMotionTest {
    private val canvas = SculptCanvas.Buffer(32).canvas
    private val spine = canvas.dragon

    @Test fun vertebraeStayConnectedAfterTurningDivingAndFaceClearance() {
        for (flight in DragonFlight.entries) for (action in listOf(SceneAction.GLIDE, SceneAction.BANK)) {
            for (i in 0..96) {
                val t = i / 12f
                val angle = sin(t) * 2.95f
                canvas.reset(yaw = angle, pitch = 0.2f * cos(t))
                val frame = SceneFrame(action, intensity = 1f, seconds = t, facing = angle,
                    turning = cos(t), turnBank = cos(t - 0.12f), turnLag = 0.4f * cos(t - 0.18f))
                val pose = StackPose(animSec = t, scene = frame, balanceX = sin(t), balanceY = cos(t),
                    depth = 0.72f * sin(2f * t), reach = max(0f, cos(t)), earLag = sin(3f * t))
                spine.solve(canvas, flight, pose)
                for (joint in 1 until flight.joints) {
                    val length = (spine.points[joint] - spine.points[joint - 1]).len()
                    assertEquals(flight.length, length, 0.001f, "$flight $action t=$t #$joint")
                }
            }
        }
    }

    @Test fun emberDoesNotSkipAVertebraAtTheTightestBend() {
        val flight = DragonFlight.EMBER
        val previous = Array(flight.joints) { SculptCanvas.Vec3() }
        for (action in listOf(SceneAction.NONE, SceneAction.GLIDE, SceneAction.BANK)) {
            for (tick in 230..320) {
                val t = tick * 0.01f
                val scene = SceneFrame(action, intensity = 1f, seconds = t)
                spine.solve(canvas, flight, StackPose(animSec = t, scene = scene))
                for (i in previous.indices) {
                    val point = spine.points[i]
                    if (tick > 230) assertTrue((point - previous[i]).len() < flight.length * 0.5f, "$action t=$t #$i")
                    previous[i].set(point.x, point.y, point.z)
                }
            }
        }
    }

    @Test fun headLeadsAndTailFinishesTheTurnAfterTheHeadHasStopped() {
        for (flight in DragonFlight.entries) {
            val base = StackPose(animSec = 0.42f)
            fun solve(turn: Float, lag: Float) {
                val scene = SceneFrame(turning = turn, turnLag = lag, turnBank = 0f)
                spine.solve(canvas, flight, base.copy(scene = scene))
            }
            solve(-0.8f, 0f)
            val left = spine.look.x
            solve(0.8f, 0f)
            assertTrue(spine.look.x > left + 0.2f, flight.name)

            val end = flight.joints - 1
            solve(0f, 0.35f)
            val head = spine.points[0].x
            val tail = spine.points[end]
            val x = tail.x
            val z = tail.z
            solve(0f, 0f)
            assertEquals(head, spine.points[0].x, flight.name)
            assertTrue(hypot(x - tail.x, z - tail.z) > 1f, flight.name)
        }
    }

    @Test fun reusingTheCanvasAcrossDifferentSpineLengthsDoesNotLeakPoses() {
        val pixels = IntArray(PixelStack.RESOLUTION * PixelStack.RESOLUTION)
        fun render(slot: Int, pose: StackPose) = PixelStack.render(PixelStack.character(slot), pose, pixels)
        val pose = StackPose(animSec = 1.3f, scene = SceneFrame(turning = 0.8f, turnLag = 0.33f))
        render(10, pose)
        val expected = pixels.copyOf()
        render(11, StackPose(animSec = 0.3f, scene = SceneFrame(SceneAction.BANK, intensity = 1f)))
        render(10, pose)
        assertContentEquals(expected, pixels)
    }
}
