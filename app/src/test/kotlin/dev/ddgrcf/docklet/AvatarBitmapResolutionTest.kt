package dev.ddgrcf.docklet

import androidx.compose.ui.graphics.asAndroidBitmap
import dev.ddgrcf.docklet.motion.AvatarResolution
import dev.ddgrcf.docklet.motion.ModelPreview
import dev.ddgrcf.docklet.motion.ModelView
import dev.ddgrcf.docklet.motion.PixelStack
import dev.ddgrcf.docklet.motion.StackPose
import dev.ddgrcf.docklet.motion.TouchZone
import dev.ddgrcf.docklet.ui.PixelFrameBuffer
import dev.ddgrcf.docklet.ui.PixelStackCache
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AvatarBitmapResolutionTest {
    @Test fun liveAndStillImagesMatchAtEachSizeWithoutSharingMutablePixels() {
        val actor = PixelStack.character(14)
        val stills = AvatarResolution.entries.associateWith { PixelStackCache.still(actor, "approval", it) }
        assertSame(stills.getValue(AvatarResolution.FULL), PixelStackCache.still(actor, "approval"))
        for ((resolution, still) in stills) {
            assertSame(still, PixelStackCache.still(actor, "approval", resolution))
            val buffer = PixelFrameBuffer(null, resolution)
            val live = buffer.render(actor, still.frame.pose, ModelView.DEFAULT)
            assertEquals(resolution.side, live.width)
            assertEquals(resolution.side, live.height)
            assertNotSame(still.image.asAndroidBitmap(), live.asAndroidBitmap())
            assertTrue(still.image.asAndroidBitmap().sameAs(live.asAndroidBitmap()))
            assertEquals(still.anchors.margins, buffer.anchors.margins)
            assertEquals(still.anchors.x("head"), buffer.anchors.x("head"), 0f)
            assertSame(live, buffer.render(actor, still.frame.pose, ModelView.DEFAULT))
            buffer.render(actor, StackPose(yaw = 1.1f), ModelView.DEFAULT)
            assertFalse(still.image.asAndroidBitmap().sameAs(live.asAndroidBitmap()))
        }
    }

    @Test fun styleChangesInvalidateCachedFrames() {
        val actor = PixelStack.character(18)
        val original = PixelStackCache.still(actor)
        assertNotSame(original, PixelStackCache.still(actor.copy(eyeArgb = 0xFFFF0088.toInt())))
        assertSame(original, PixelStackCache.still(actor))
    }

    @Test fun inspectorPixelsAlwaysMatchTheFullSizeHitMap() {
        val preview = ModelPreview()
        val buffer = PixelFrameBuffer(preview, AvatarResolution.THUMBNAIL)
        val image = buffer.render(PixelStack.character(18), StackPose(), ModelView.DEFAULT)
        assertEquals(ModelPreview.SIZE, image.width)
        assertEquals(ModelPreview.SIZE, image.height)
        assertSame(preview.anchors, buffer.anchors)
        assertEquals(TouchZone.CENTER, preview.hit(0.5f, 0.5f))
        assertNull(preview.hit(0.01f, 0.02f))
    }
}
