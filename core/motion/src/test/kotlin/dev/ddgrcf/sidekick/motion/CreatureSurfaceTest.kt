package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Basis3
import dev.ddgrcf.sidekick.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.PUPIL_DARK_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SKY_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CreatureSurfaceTest {
    @Test fun scalesHaveAnOverhangingLipWithoutOpenSeams() {
        val buf = SculptCanvas.Buffer(256)
        val c = buf.canvas
        c.reset(0f)
        c.scalePlate(Vec3(-12f, -10f), Vec3(-12f, 10f), Vec3(12f, 10f), Vec3(12f, -10f),
            0f, 0f, 3f, GOLD_ARGB, SKY_ARGB, WHITE_ARGB)
        c.finishForInspection()
        fun depth(x: Int, y: Int) = buf.depth[(128 + y) * buf.side + 128 + x]
        for (x in -11..11) for (y in -9..9) assertTrue(depth(x, y) >= 0f, "$x, $y")
        assertTrue(depth(-16, 0) > 0f)
        assertTrue(depth(-4, 0) > depth(9, 0))
        assertTrue(depth(-4, 0) > depth(-4, 8))
    }

    @Test fun gazeMovesInsideSocketAndCorneaDisappearsBehindIt() {
        val buf = SculptCanvas.Buffer(256)
        val eye = Basis3(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        fun render(gaze: Float, yaw: Float = 0f): List<Int> {
            buf.canvas.reset(yaw)
            buf.canvas.creatureEye(eye, 12f, 10f, SKY_ARGB, gaze, 0f, 0.36f)
            buf.canvas.finishForInspection()
            return buf.out.indices.filter { buf.out[it] == PUPIL_DARK_ARGB }.map { it % buf.side }
        }
        val left = render(-1f)
        val mask = buf.mask.copyOf()
        val right = render(1f)
        assertContentEquals(mask, buf.mask)
        assertTrue(left.average() < right.average() - 3f)
        assertTrue(render(0f, kotlin.math.PI.toFloat()).isEmpty())
    }

    @Test fun koiBlinkAndHorizontalGazeKeepTheEyeSocketsOnTheSameGillPlate() {
        val preview = ModelPreview()
        val koi = PixelStack.characters.first { it.id == "koi_fish" }
        val pose = StackPose(animSec = 0.3f, gazeX = -1f)
        preview.render(koi, pose, ModelView.DEFAULT)
        val before = AvatarAnchors().also { it.copyFrom(preview.anchors) }
        preview.render(koi, pose.copy(blink = true, gazeX = 1f), ModelView.DEFAULT)
        for (eye in listOf("eyeL", "eyeR")) {
            assertEquals(before.x(eye), preview.anchors.x(eye), 0.0001f)
            assertEquals(before.y(eye), preview.anchors.y(eye), 0.0001f)
        }
    }
}
