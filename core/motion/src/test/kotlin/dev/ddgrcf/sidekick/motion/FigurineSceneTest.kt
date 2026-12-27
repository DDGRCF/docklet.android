package dev.ddgrcf.sidekick.motion

import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue

class FigurineSceneTest {
    private val size = PixelStack.RESOLUTION
    private val anchors = AvatarAnchors()

    private fun draw(id: String, yaw: Float): IntArray {
        val actor = PixelStack.characters.first { it.id == id }
        return PixelStack.renderFrame(actor, StackPose(yaw = yaw, outline = false, ao = false), anchors)
    }

    @Test fun farEyeNarrowsButStaysAttachedWhenTurningInEitherDirection() {
        for (slot in RoomModels.dolls) {
            val actor = PixelStack.character(slot)
            val id = actor.id
            val color = if (actor.screenFace) actor.eyeArgb else SculptCanvas.PUPIL_DARK_ARGB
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

    @Test fun blinkClosesBothIrisesWithoutMovingTheSkull() {
        for (slot in RoomModels.dolls + RoomModels.pets) {
            val actor = PixelStack.character(slot)
            fun light(eye: String, closed: Boolean): Int {
                val pixels = PixelStack.renderFrame(actor, StackPose(blink = closed, outline = false, ao = false), anchors)
                val x = (anchors.x(eye) * size).roundToInt()
                val y = (anchors.y(eye) * size).roundToInt()
                var count = 0
                for (j in y - 9..y + 4) for (i in x - 10..x + 8) {
                    if (pixels[j * size + i] == SculptCanvas.WHITE_ARGB) count++
                }
                return count
            }
            for (eye in listOf("eyeL", "eyeR")) {
                val open = light(eye, false)
                val x = anchors.x(eye)
                val y = anchors.y(eye)
                val shut = light(eye, true)
                assertTrue(open > shut + 5, "${actor.id} $eye $open $shut")
                assertTrue(anchors.x(eye) == x && anchors.y(eye) == y, actor.id)
            }
        }
    }

    @Test fun movingJointsAndSharedMeshLeaveNoStateInTheNextPortrait() {
        val moving = StackPose(yaw = 1.7f, neck = 0.31f, pawL = 4f, stepLift = 0.9f, reach = 1f)
        for (slot in RoomModels.dolls) {
            val actor = PixelStack.character(slot)
            val front = PixelStack.renderFrame(actor, StackPose(), anchors).copyOf()
            PixelStack.renderFrame(actor, moving, anchors)
            PixelStack.renderFrame(PixelStack.character((slot + 1) % RoomModels.dolls.size), moving, anchors)
            assertContentEquals(front, PixelStack.renderFrame(actor, StackPose(), anchors), actor.id)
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
