package dev.ddgrcf.docklet.motion

import java.util.concurrent.FutureTask
import kotlin.test.*

class AvatarResolutionTest {
    @Test fun allCharactersKeepTheirFramingAndLandmarksAtEveryResolution() {
        assertEquals(RoomModels.slots.size, PixelStack.characters.size)
        assertEquals(128, AvatarResolution.THUMBNAIL.side)
        assertEquals(192, AvatarResolution.LIST.side)
        assertEquals(384, AvatarResolution.FULL.side)
        val pose = StackPose(yaw = -0.29f, roll = 0.12f, bobY = -2f, squash = 1.03f, animSec = 0.31f)
        val parts = listOf("body", "head", "eyeL", "eyeR", "mouth", "pawL", "pawR", "feet")
        for (actor in PixelStack.characters) {
            val reference = AvatarAnchors()
            val full = PixelStack.renderFrame(actor, pose, reference)
            assertEquals(384 * 384, full.size)
            val coverage = full.count { it ushr 24 != 0 }.toFloat() / full.size
            assertTrue(coverage in 0.01f..0.95f, actor.id)
            for (tier in listOf(AvatarResolution.LIST, AvatarResolution.THUMBNAIL)) {
                val anchors = AvatarAnchors()
                val frame = PixelStack.renderFrame(actor, pose, tier, anchors)
                val label = "${actor.id} $tier"
                assertEquals(tier.side * tier.side, frame.size, label)
                val visible = frame.count { it ushr 24 != 0 }
                assertTrue(visible in 1 until frame.size, label)
                assertEquals(coverage, visible.toFloat() / frame.size, 0.05f, label)
                for (part in parts) {
                    assertEquals(reference.x(part), anchors.x(part), 0.0001f, "$label $part.x")
                    assertEquals(reference.y(part), anchors.y(part), 0.0001f, "$label $part.y")
                }
            }
        }
    }

    @Test fun eachThreadReusesItsOwnRasterPerResolutionAndClearsItBetweenActors() {
        val actor = PixelStack.character(23)
        val pose = StackPose()
        fun frames() = AvatarResolution.entries.associateWith { PixelStack.renderFrame(actor, pose, it) }
        val initial = frames()
        assertSame(initial.getValue(AvatarResolution.FULL), PixelStack.renderFrame(actor, pose))
        val task = FutureTask { frames() }
        Thread(task).start()
        val other = task.get()
        for ((tier, pixels) in initial) {
            assertNotSame(other.getValue(tier), pixels)
            assertContentEquals(other.getValue(tier), pixels)
            assertSame(pixels, PixelStack.renderFrame(PixelStack.character(21), StackPose(yaw = 0.6f), tier))
            assertContentEquals(other.getValue(tier), PixelStack.renderFrame(actor, pose, tier))
        }
    }
}
