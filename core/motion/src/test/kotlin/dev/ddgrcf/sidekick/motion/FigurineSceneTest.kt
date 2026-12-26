package dev.ddgrcf.sidekick.motion

import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertTrue

class FigurineSceneTest {
    private val size = PixelStack.RESOLUTION
    private val anchors = AvatarAnchors()

    private fun draw(id: String, yaw: Float): IntArray {
        val actor = PixelStack.characters.first { it.id == id }
        return PixelStack.renderFrame(actor, StackPose(yaw = yaw, outline = false, ao = false), anchors)
    }

    @Test fun farEyeNarrowsButStaysAttachedWhenTurningInEitherDirection() {
        for (id in listOf("robot", "bunny", "lion", "cat", "tiger", "dog", "fox")) {
            val color = if (id != "robot" && id != "bunny") SculptCanvas.PUPIL_DARK_ARGB else
                PixelStack.characters.first { it.id == id }.eyeArgb
            fun area(yaw: Float, eye: String): Int {
                val pixels = draw(id, yaw)
                val x = (anchors.x(eye) * size).roundToInt()
                val y = (anchors.y(eye) * size).roundToInt()
                var count = 0
                for (j in y - 14..y + 14) for (i in x - 12..x + 12) {
                    if (pixels[j * size + i] == color) count++
                }
                return count
            }
            for (side in listOf(-1f, 1f)) {
                val far = if (side > 0f) "eyeR" else "eyeL"
                val front = area(0f, far)
                val turned = area(side * 0.81f, far)
                assertTrue(turned > 0.16f * front && turned < 0.88f * front, "$id $far $turned / $front")
            }
        }
    }

    @Test fun darkDisplayRemainsBetweenTheRobotEyesAtObliqueAngles() {
        for (yaw in listOf(-0.96f, -0.78f, 0.78f, 0.96f)) {
            val pixels = draw("robot", yaw)
            val x = ((anchors.x("eyeL") + anchors.x("eyeR")) * size * 0.5f).roundToInt()
            val y = (anchors.y("eyeL") * size).roundToInt()
            for (j in y - 6..y + 6) {
                val color = pixels[j * size + x]
                assertTrue(color != 0 && (color ushr 16 and 255) < 150, "$yaw $j")
            }
        }
    }
}
