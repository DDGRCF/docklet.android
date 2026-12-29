package dev.ddgrcf.docklet.ui

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.widget.ImageView
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.ddgrcf.docklet.data.UiPart
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.Base64
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

// 限制正在播放的卡片数。全屏查看不排队，失焦的聊天窗口会释放名额。
private val inlinePlayers = Semaphore(2)

internal fun UiPart.Media.canAnimate(): Boolean {
    if (Build.VERSION.SDK_INT < 28) return false
    val mime = inferMediaMime(name, mimeType)
    return mime == "image/gif" || mime == "image/webp"
}

/** 只观察动图自身的位置。单聊和群聊在不同的滚动容器中，移动时不重组整张列表。 */
internal class ImageMotion(private val density: Float) {
    private var lastY = 0f
    private var lastTime = -1L
    private var resumeAt = 0L
    var fast by mutableStateOf(false)
        private set

    fun moved(y: Float, now: Long) {
        val elapsed = now - lastTime
        if (lastTime >= 0 && elapsed in 1..120 && abs(y - lastY) * 1000 >= 900 * density * elapsed) {
            fast = true
            resumeAt = now + 160
        }
        lastY = y
        lastTime = now
    }

    suspend fun awaitIdle(now: () -> Long) {
        while (fast) {
            val remaining = resumeAt - now()
            if (remaining <= 0) fast = false else delay(remaining)
        }
    }
}

@RequiresApi(28)
internal fun decodeAnimation(context: Context, location: String?, maxEdge: Int, thumbnail: String? = null): Drawable? {
    return try {
        val source = when {
            // Bridge 对小图保留原始字节，静态 JPEG/PNG 缩略图无需二次解码。
            location == null -> {
                if (thumbnail == null || thumbnail.length !in 1..65536 ||
                    !(thumbnail.startsWith("R0lGOD") || thumbnail.startsWith("UklGR"))) return null
                ImageDecoder.createSource(ByteBuffer.wrap(Base64.getDecoder().decode(thumbnail)))
            }
            location.startsWith("/") -> ImageDecoder.createSource(File(location))
            location.startsWith("content://") -> ImageDecoder.createSource(context.contentResolver, Uri.parse(location))
            else -> return null
        }
        ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
            val size = info.size
            val edge = maxOf(size.width, size.height)
            if (!info.isAnimated) {
                // 静态 WebP 已有缓存的预览，避免再次分配整张原图。
                decoder.setTargetSize(1, 1)
            } else if (edge > maxEdge) {
                val scale = maxEdge.toFloat() / edge
                decoder.setTargetSize((size.width * scale).roundToInt().coerceAtLeast(1),
                    (size.height * scale).roundToInt().coerceAtLeast(1))
            }
        } as? AnimatedImageDrawable
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

@Composable
private fun playbackWindowActive(): Boolean {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    return lifecycle == Lifecycle.State.RESUMED && LocalWindowInfo.current.isWindowFocused
}

/** 每个可见位置独占自己的播放进度和回调。全局位图缓存只保存静态帧。 */
@Composable
internal fun rememberMediaAnimation(
    media: UiPart.Media,
    resolvedPath: String?,
    maxEdge: Int,
    inline: Boolean,
): Drawable? {
    if (!media.canAnimate() || !playbackWindowActive()) return null
    val session = LocalDownloads.current
    val context = LocalContext.current
    val location = resolvedPath ?: media.localUri
    return key(media.mediaId, location, media.thumbnailB64, maxEdge, session) {
        var animation by remember { mutableStateOf<Drawable?>(null) }
        LaunchedEffect(Unit) {
            val path = location ?: session?.store?.cachedMediaPath(session.bridge, media)
            if (path == null && media.thumbnailB64.isNullOrEmpty()) return@LaunchedEffect
            if (Build.VERSION.SDK_INT < 28) return@LaunchedEffect
            suspend fun decode() = withContext(imagePreviewDispatcher) {
                decodeAnimation(context, path, maxEdge, media.thumbnailB64)
            }
            if (inline) {
                inlinePlayers.withPermit {
                    animation = decode() ?: return@withPermit
                    awaitCancellation()
                }
            } else animation = decode()
        }
        animation
    }
}

@Composable
internal fun InlineAnimation(
    media: UiPart.Media,
    path: String?,
    maxEdge: Int,
    label: String,
    visible: Boolean,
    poster: @Composable () -> Unit,
) {
    if (!visible || !media.canAnimate()) {
        poster()
        return
    }
    val density = LocalDensity.current.density
    val motion = remember(density, media.mediaId, path) { ImageMotion(density) }
    if (motion.fast) LaunchedEffect(motion) { motion.awaitIdle(SystemClock::uptimeMillis) }
    val animation = rememberMediaAnimation(media, path, maxEdge.coerceAtMost(720), inline = true)
    if (animation == null) {
        poster()
        return
    }
    Box(Modifier.fillMaxSize().onGloballyPositioned {
        motion.moved(it.positionInWindow().y, SystemClock.uptimeMillis())
    }) {
        AnimationView(animation, label, playing = !motion.fast,
            crop = media.width > 0 && media.height > 0, modifier = Modifier.matchParentSize())
    }
}

@Composable
internal fun AnimationView(drawable: Drawable, label: String, playing: Boolean, modifier: Modifier, crop: Boolean = false) {
    AndroidView(
        modifier = modifier,
        factory = { ImageView(it) },
        update = { view ->
            view.contentDescription = label
            view.scaleType = if (crop) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
            if (view.drawable !== drawable) {
                (view.drawable as? Animatable)?.stop()
                view.setImageDrawable(drawable)
            }
            val player = drawable as Animatable
            if (playing && !player.isRunning) player.start()
            if (!playing && player.isRunning) player.stop()
        },
        onRelease = { view ->
            (view.drawable as? Animatable)?.stop()
            view.setImageDrawable(null)
        },
    )
}
