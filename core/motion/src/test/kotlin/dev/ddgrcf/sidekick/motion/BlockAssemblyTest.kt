package dev.ddgrcf.sidekick.motion

import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BlockAssemblyTest {
    @Test fun theSealClosesTheCaseFromEveryDirection() {
        val b = SculptCanvas.Buffer()
        val c = b.canvas
        for (angle in 0..15) for (pitch in listOf(-0.7f, 0f, 0.7f)) {
            c.reset(angle * PI.toFloat() / 8f, pitch)
            c.casing(0f, 0f, 0f, 38f, 31f, 34f, SculptCanvas.WHITE_ARGB, SculptCanvas.CREAM_ARGB,
                SculptCanvas.OUTLINE_ARGB, cut = 5.2f)
            c.finishForInspection()
            // 外壳分三段。透过侧面和肩部的接缝应始终能看到密封层或壳体。
            for (z in -26..26) for (y in -22..22 step 4) {
                val x = c.pxOf(0f, y.toFloat(), z.toFloat()).roundToInt()
                val row = c.pyOf(0f, y.toFloat(), z.toFloat()).roundToInt()
                assertTrue(b.mask[row * b.side + x], "angle=$angle pitch=$pitch y=$y z=$z")
            }
        }
    }

    @Test fun bothProfilesOfTheBlockDinosaurExposeThePixelIris() {
        val actor = PixelStack.characters.single { it.id == "cube_dino" }
        for (halfTurn in 0..1) {
            val pose = StackPose(yaw = actor.body.frontYaw + halfTurn * PI.toFloat())
            val frame = PixelStack.renderFrame(actor, pose)
            assertTrue(frame.count { it == actor.eyeArgb } > 24, "halfTurn=$halfTurn")
        }
    }

    @Test fun windowReflectionsLeaveTheIrisInFrontAtObliqueAngles() {
        val b = SculptCanvas.Buffer()
        val c = b.canvas
        for (angle in listOf(-0.94f, 0f, 0.94f)) {
            c.reset(angle, 0.26f)
            c.glass(0f, 0f, 0f, 26f, 21f, 2.6f)
            c.finishForInspection()
            for (side in -1..1 step 2) {
                val x = side * 11f
                val y = -4f
                val z = 3.2f
                val col = c.pxOf(x, y, z + 0.3f).roundToInt()
                val row = c.pyOf(x, y, z + 0.3f).roundToInt()
                val i = row * b.side + col
                val pane = b.depth[i]
                c.blockEye(StackPose(), x, y, z, 5.2f, SculptCanvas.MINT_ARGB, side)
                c.finishForInspection()
                assertTrue(b.depth[i] > pane)
                assertEquals(SculptCanvas.MINT_ARGB, b.out[i])
            }
        }
    }
}
