package dev.ddgrcf.docklet

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Animatable
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.docklet.data.UiPart
import dev.ddgrcf.docklet.ui.*
import java.io.File
import java.util.Base64
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class AnimatedMediaTest {
    @Test fun onlyGifAndWebpAreCandidates() {
        val gif = UiPart.Media("id", "image", "application/octet-stream", "demo.GIF")
        assertTrue(gif.canAnimate())
        assertTrue(gif.copy(mimeType = "image/webp; charset=binary", name = "image").canAnimate())
        assertFalse(gif.copy(name = "test.jpg").canAnimate())
    }

    @Test @Config(sdk = [27])
    fun androidEightKeepsPoster() {
        assertFalse(UiPart.Media("id", "image", "image/gif", "a.gif").canAnimate())
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun decodeDetectsMultipleFramesAndLimitsSize() {
        val context = RuntimeEnvironment.getApplication()
        val file = File(context.cacheDir, "docklet_media/animated-media-test").apply { parentFile!!.mkdirs() }
        // 4 × 2，红蓝两帧。用相同的文件路径验证解码器按内容识别格式。
        for (fixture in listOf(GIF, WEBP)) {
            file.writeBytes(Base64.getDecoder().decode(fixture))
            val image = decodeAnimation(context, file.path, 2)
            assertTrue(image is AnimatedImageDrawable)
            assertEquals(2, image!!.intrinsicWidth)
            assertEquals(1, image.intrinsicHeight)
            assertTrue(decodeAnimation(context, null, 4, fixture) is AnimatedImageDrawable)
            val local = requireNotNull(localAttachment(context, file, "image", "image/gif"))
            assertTrue(decodeAnimation(context, local.uri.toString(), 4) is AnimatedImageDrawable)
        }
        file.writeBytes(Base64.getDecoder().decode(STILL))
        assertNull(decodeAnimation(context, file.path, 2))
        assertNull(decodeAnimation(context, null, 2, STILL))
        assertNull(decodeAnimation(context, null, 2, "R0lGOD?"))
        file.writeText("GIF89a")
        assertNull(decodeAnimation(context, file.path, 2))
        file.delete()
        assertNull(decodeAnimation(context, file.path, 2))
    }

    @Test fun fastScrollStaysPausedUntilMotionSettles() = runTest {
        val motion = ImageMotion(2f)
        motion.moved(0f, 0)
        motion.moved(16f, 16)
        assertFalse(motion.fast)
        motion.moved(-64f, 32)
        assertTrue(motion.fast)
        motion.moved(-124f, 48)
        motion.awaitIdle { 32L + testScheduler.currentTime }
        assertEquals(176L, testScheduler.currentTime)
        assertFalse(motion.fast)
    }

    private companion object {
        const val GIF = "R0lGODlhBAACAPAAAP8AAAAAACH/C05FVFNDQVBFMi4wAwEAAAAh+QQACgAAACwAAAAABAACAAACA4RvBQAh+QQACgAAACwAAAAABAACAIAAAP8AAAACA4RvBQA7"
        const val WEBP = "UklGRsAAAABXRUJQVlA4WAoAAAACAAAAAwAAAQAAQU5JTQYAAAD/////AABBTk1GSAAAAAAAAAAAAAMAAAEAAGQAAAJWUDggMAAAANABAJ0BKgQAAgACADQloAJ0ugH4AAOwAP7wxAv/ILlhdcjX/yA/5Af8gP/48gAAAEFOTUZEAAAAAAAAAAAAAwAAAQAAZAAAAFZQOCAsAAAAlAEAnQEqBAACAAAANCWgAnS6AAOYAP75k2//kB//kB//kB//ID/iF3sgMAA="
        const val STILL = "UklGRjwAAABXRUJQVlA4IDAAAADQAQCdASoEAAIAAgA0JaACdLoB+AADsAD+8MQL/yC5YXXI1/8gP+QH/ID/+PIAAAA="
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class AnimationPlaybackTest {
    @get:Rule val ui = createComposeRule()

    @Test fun pausesResumesAndDetachesWhenRemoved() {
        val player = object : Drawable(), Animatable {
            private var active = false
            override fun start() { active = true }
            override fun stop() { active = false }
            override fun isRunning() = active
            override fun draw(canvas: Canvas) = Unit
            override fun setAlpha(alpha: Int) = Unit
            override fun setColorFilter(colorFilter: ColorFilter?) = Unit
            @Deprecated("Deprecated in Android")
            override fun getOpacity() = PixelFormat.TRANSLUCENT
        }
        val visible = mutableStateOf(true)
        val playing = mutableStateOf(true)
        ui.setContent {
            if (visible.value) AnimationView(player, "GIF", playing.value, Modifier)
        }
        ui.runOnIdle { assertTrue(player.isRunning); playing.value = false }
        ui.runOnIdle { assertFalse(player.isRunning); playing.value = true }
        ui.runOnIdle { assertTrue(player.isRunning); visible.value = false }
        ui.runOnIdle {
            assertFalse(player.isRunning)
            assertNull(player.callback)
        }
    }
}
