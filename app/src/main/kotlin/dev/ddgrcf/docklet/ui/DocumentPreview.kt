package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import kotlin.math.roundToInt

internal fun documentType(name: String, mime: String = ""): String? =
    when (val ext = name.substringAfterLast('.', "").lowercase()) {
        "svg", "json", "csv", "tsv" -> ext
        "md", "markdown" -> "md"
        "html", "htm", "xhtml" -> "html"
        else -> when (mime.substringBefore(';').trim().lowercase()) {
            "image/svg+xml" -> "svg"
            "text/html", "application/xhtml+xml" -> "html"
            "text/markdown" -> "md"
            "text/csv" -> "csv"
            "text/tab-separated-values" -> "tsv"
            "application/json", "text/json" -> "json"
            else -> null
        }
    }

internal fun offlineDocument(html: String): String {
    val policy = """<meta http-equiv="Content-Security-Policy" content="default-src 'none'; connect-src 'none'; img-src data: blob:; style-src 'unsafe-inline'; font-src data:; script-src 'unsafe-inline'; frame-src 'none'; form-action 'none'; base-uri 'none'">"""
    val start = htmlDoctypeEnd(html)
    return html.substring(0, start) + policy + html.substring(start)
}

@Suppress("SetJavaScriptEnabled")
internal fun offlineWebView(context: Context, interactive: Boolean, dark: Boolean, ready: () -> Unit = {}): WebView =
    WebView(context).apply {
        setBackgroundColor(if (dark) 0xff0d1117.toInt() else android.graphics.Color.WHITE)
        settings.apply {
            blockNetworkLoads = true
            javaScriptEnabled = interactive
            domStorageEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            builtInZoomControls = interactive
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            mediaPlaybackRequiresUserGesture = true
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?) = true
            override fun onPageFinished(view: WebView?, url: String?) = ready()
        }
    }

// 只有最上层预览中的缩略图可以加载。没有弹窗时，页面和栈顶都为 null。
private val previewOwners = mutableStateListOf<Any>()
internal val LocalPreviewOwner = staticCompositionLocalOf<Any?> { null }

@Composable
internal fun rememberPreviewOwner(): Any {
    val owner = remember { Any() }
    DisposableEffect(owner) {
        previewOwners.add(owner)
        onDispose { previewOwners.remove(owner) }
    }
    return owner
}

@Composable
internal fun isPreviewForeground() = LocalPreviewOwner.current === previewOwners.lastOrNull()

// 仅在生成静态缩略图期间创建 WebView。同一进程最多一个生成任务，列表只持有位图。
private val snapshotLock = Mutex()

internal fun documentSnapshotKey(
    source: String, svg: Boolean, dark: Boolean, width: Int, height: Int, adaptive: Boolean,
) = "doc:$adaptive:$svg:$dark:$width:$height:${UUID.nameUUIDFromBytes(source.toByteArray())}"

private suspend fun capture(
    context: Context, source: String, svg: Boolean, dark: Boolean, width: Int, height: Int,
    adaptive: Boolean,
): ImageBitmap? {
    val key = withContext(Dispatchers.Default) {
        documentSnapshotKey(source, svg, dark, width, height, adaptive)
    }
    RenderCaches.getBitmap(key)?.let { return it }
    delay(280)
    return snapshotLock.withLock {
        RenderCaches.getBitmap(key)?.let { return@withLock it }
        val html = withContext(Dispatchers.Default) {
            offlineDocument(buildSandboxedHtmlDocument(source, svg, dark))
        }
        val loaded = CompletableDeferred<Unit>()
        val view = offlineWebView(context, false, dark) { loaded.complete(Unit) }
        try {
            view.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            val widthSpec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(height,
                if (adaptive) View.MeasureSpec.AT_MOST else View.MeasureSpec.EXACTLY)
            view.measure(widthSpec, heightSpec)
            val initialHeight = if (adaptive) (48 * context.resources.displayMetrics.density).roundToInt() else height
            view.layout(0, 0, width, initialHeight.coerceIn(1, height))
            view.loadDataWithBaseURL("about:blank", html, "text/html", "UTF-8", null)
            withTimeoutOrNull(3000) {
                loaded.await()
                if (adaptive) {
                    // 离屏 WebView 没有父布局来处理加载后的 requestLayout，手动完成一次测量。
                    delay(60)
                    view.forceLayout()
                    view.measure(widthSpec, heightSpec)
                    val measured = view.measuredHeight.takeIf { it > 0 }
                        ?: (view.contentHeight * context.resources.displayMetrics.density).roundToInt()
                    view.layout(0, 0, width, measured.coerceAtLeast(initialHeight).coerceAtMost(height))
                }
                delay(if (adaptive) 40 else 100)
                // 页面按卡片的真实宽度排版，只有截图按比例缩小，避免窄屏文字换行错位。
                val scale = minOf(1f, 1080f / width, 800f / view.height)
                val bitmap = Bitmap.createBitmap(
                    (width * scale).roundToInt().coerceAtLeast(1),
                    (view.height * scale).roundToInt().coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888,
                )
                view.draw(Canvas(bitmap).apply { scale(scale, scale) })
                bitmap.asImageBitmap().also { RenderCaches.putBitmap(key, it) }
            }
        } finally {
            view.stopLoading()
            view.destroy()
        }
    }
}

private sealed interface SnapshotState {
    data object Pending : SnapshotState
    data object Unavailable : SnapshotState
    data class Ready(val image: ImageBitmap) : SnapshotState
}

@Composable
internal fun BoxWithConstraintsScope.DocumentSnapshot(
    code: String, svg: Boolean, visible: Boolean, hint: String,
    showHintBadge: Boolean = true,
    onMeasured: ((Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val dark = DockletThemeExtras.colors.isDark
    val inspect = LocalInspectionMode.current
    val adaptive = onMeasured != null
    val width = if (adaptive) constraints.maxWidth.coerceAtLeast(1) else constraints.maxWidth.coerceIn(1, 1080)
    val height = if (adaptive) constraints.maxHeight.coerceAtLeast(1) else (width * constraints.maxHeight.toFloat() /
        constraints.maxWidth.coerceAtLeast(1)).toInt().coerceIn(1, 800)
    val paused = !visible || !isPreviewForeground()
    val snapshot by key(code, svg, dark, width, height, adaptive, inspect) {
        produceState<SnapshotState>(SnapshotState.Pending, paused) {
            if (paused || inspect || value is SnapshotState.Ready) return@produceState
            value = SnapshotState.Pending
            val image = try {
                if (code.length > 512 * 1024) null else withContext(Dispatchers.Main.immediate) {
                    capture(context, code, svg, dark, width, height, adaptive)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: RuntimeException) {
                null
            }
            value = image?.let { SnapshotState.Ready(it) } ?: SnapshotState.Unavailable
        }
    }
    val image = (snapshot as? SnapshotState.Ready)?.image
    if (image != null) {
        if (onMeasured != null) LaunchedEffect(image, width) {
            onMeasured((image.height.toFloat() * width / image.width).roundToInt())
        }
        Image(image, tr(R.string.docklet_document_preview), Modifier.fillMaxSize(),
            alignment = Alignment.TopCenter,
            contentScale = if (adaptive) ContentScale.FillWidth else ContentScale.FillBounds)
    } else if (snapshot == SnapshotState.Unavailable) {
        Text(
            code.take(800),
            modifier = Modifier.fillMaxSize().padding(start = 14.dp, top = 14.dp, end = 14.dp, bottom = 42.dp),
            style = MaterialTheme.typography.bodySmall,
            overflow = TextOverflow.Ellipsis,
        )
    } else {
        DocumentPlaceholderCanvas(
            busy = !paused,
            label = if (showHintBadge) hint else null,
        )
    }
}

@Composable
private fun DocumentPlaceholderCanvas(
    busy: Boolean,
    label: String?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val extras = DockletThemeExtras.colors
    Box(modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, top = 14.dp, end = 14.dp, bottom = 42.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(0.48f)
                    .height(11.dp)
                    .background(colors.surfaceContainerHighest.copy(alpha = 0.78f), RoundedCornerShape(4.dp)),
            )
            Box(
                Modifier
                    .fillMaxWidth(0.76f)
                    .height(9.dp)
                    .background(colors.surfaceContainerHighest.copy(alpha = 0.58f), RoundedCornerShape(4.dp)),
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = 2.dp)
                    .background(colors.surfaceContainerHighest.copy(alpha = 0.45f), RoundedCornerShape(8.dp)),
            )
        }
        if (!label.isNullOrBlank()) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp),
                shape = RoundedCornerShape(8.dp),
                color = colors.surface.copy(alpha = 0.92f),
                border = BorderStroke(0.5.dp, extras.hairline),
                shadowElevation = 1.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.6.dp,
                            color = colors.primary,
                        )
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// 同一条回复可能有多个文档。占位、失败、读缓存和缩略图必须使用同一布局尺寸。
private val DocumentPreviewHeight = 208.dp

@Composable
internal fun DocumentThumbnail(lang: String, code: String, open: () -> Unit) {
    val svg = remember(lang, code) { isSvgBlock(lang, code) }
    var visible by remember { mutableStateOf(false) }
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(DocumentPreviewHeight).onVisibilityChanged(minFractionVisible = 0.05f) { visible = it }.clipToBounds().clickable(onClickLabel = tr(R.string.docklet_full_screen_preview), onClick = open).testTag("document_thumbnail"),
        contentAlignment = Alignment.Center,
    ) {
        if (lang in setOf("md", "json", "csv", "tsv")) {
            // Keep the thumbnail passive. Nested links and code actions belong to the full viewer.
            val excerpt by produceState(androidx.compose.ui.text.AnnotatedString(""), lang, code, visible) {
                if (visible) value = withContext(Dispatchers.Default) {
                    if (lang == "md") markdownExcerpt(code)
                    else androidx.compose.ui.text.AnnotatedString(code.take(800))
                }
            }
            Text(
                excerpt, Modifier.fillMaxSize().padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 36.dp),
                style = MaterialTheme.typography.bodyMedium,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        } else {
            DocumentSnapshot(code, svg, visible, tr(R.string.docklet_tap_for_full_preview), showHintBadge = false)
        }
        PreviewFullscreenBadge(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp),
        )
    }
}

@Composable
internal fun PreviewFullscreenBadge(
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val extras = DockletThemeExtras.colors
    val view = LocalView.current
    val shape = RoundedCornerShape(8.dp)
    val bg = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
    val border = BorderStroke(0.5.dp, extras.hairline)
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Fullscreen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = tr(R.string.docklet_full_screen_preview),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (onClick != null) {
        Surface(
            onClick = {
                DockletHaptics.tick(view)
                onClick()
            },
            modifier = modifier,
            shape = shape,
            color = bg,
            border = border,
            shadowElevation = 1.dp,
            content = content,
        )
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = bg,
            border = border,
            shadowElevation = 1.dp,
            content = content,
        )
    }
}

@Composable
internal fun DocumentAttachment(
    media: dev.ddgrcf.docklet.data.UiPart.Media,
    lang: String,
    resolvedPath: String?,
    loading: Boolean,
    error: String?,
    request: () -> Unit,
    openFile: () -> Unit,
) {
    val notifyUser = rememberSessionNotice()
    val view = LocalView.current
    val extras = DockletThemeExtras.colors
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var expanded by remember(media.mediaId) { mutableStateOf(false) }
    var copied by remember(media.mediaId) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    val session = LocalDownloads.current
    val downloadKey = remember(session, media) { session?.request(media)?.key }
    val rows = session?.store?.rows?.collectAsState()
    // 只观察当前文档的下载阶段。字节进度由右侧下载按钮单独绘制。
    val saving by remember(downloadKey, rows) {
        derivedStateOf { rows?.value?.firstOrNull { it.key == downloadKey }?.progress?.active == true }
    }
    var openWhenReady by remember(media.mediaId) { mutableStateOf(false) }
    val path = resolvedPath ?: media.localUri?.takeIf { it.startsWith("/") }
    var unreadable by remember(media.mediaId, path) { mutableStateOf(false) }
    val source by produceState<String?>(null, path, media.mediaId) {
        value = null
        if (path != null) value = withContext(Dispatchers.IO) {
            val file = java.io.File(path)
            if (file.length() in 1..2097152L) runCatching {
                file.inputStream().use { readPreviewBytes(it)?.decodeToString() }
            }.getOrNull() else null
        }
        unreadable = path != null && value == null
    }
    // 下载结束后复用同一缓存。取消预览不会因为 loading 变回 false 而重试。
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(media.mediaId, path, saving, openWhenReady, error, visible) {
        if (path == null && !saving && !loading && media.mediaId.isNotBlank() && error == null &&
            (openWhenReady || (visible && media.sizeBytes in 1..524288L))
        ) {
            request()
        }
    }
    val text = source
    LaunchedEffect(text, openWhenReady, error, unreadable) {
        if (openWhenReady) {
            when {
                error != null -> openWhenReady = false
                unreadable -> {
                    openWhenReady = false
                    openFile()
                }
                text != null -> {
                    openWhenReady = false
                    expanded = true
                }
            }
        }
    }
    val open: () -> Unit = {
        when {
            text != null -> expanded = true
            unreadable || error != null || media.sizeBytes !in 1..2097152L || media.mediaId.isBlank() -> openFile()
            else -> openWhenReady = true
        }
    }
    fun copy() {
        if (text == null) return
        clipboard.setText(androidx.compose.ui.text.AnnotatedString(text))
        notifyUser(tr(R.string.docklet_source_copied))
    }
    Surface(Modifier.fillMaxWidth().onVisibilityChanged(minDurationMs = 160L, minFractionVisible = 0.05f) { visible = it },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, extras.hairline)) {
        Column {
            if (text != null) DocumentThumbnail(lang, text, open)
            else {
                val busyState = openWhenReady || saving || loading
                val statusLabel = when {
                    openWhenReady -> tr(R.string.docklet_opens_automatically_when_ready)
                    saving -> tr(R.string.docklet_preview_available_after_download)
                    loading -> tr(R.string.docklet_preparing_preview)
                    error != null -> tr(R.string.docklet_failed_to_load_tap_to_retry)
                    else -> tr(R.string.docklet_tap_to_view)
                }
                DocumentPlaceholderCanvas(
                    busy = busyState,
                    label = statusLabel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(DocumentPreviewHeight)
                        .clickable(onClick = open),
                )
            }
            HairlineDivider()
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(lang.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(media.caption.ifBlank { media.name }, Modifier.weight(1f), maxLines = 1,
                    overflow = if (media.caption.isBlank()) TextOverflow.MiddleEllipsis else TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium)
                if (text == null) Spacer(Modifier.width(48.dp)) else IconButton(onClick = {
                    DockletHaptics.tick(view)
                    copy()
                    copied = true
                }) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else ActionIcons.Copy,
                        contentDescription = tr(R.string.docklet_copy_source),
                        tint = if (copied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp),
                    )
                }
                DownloadAction(media)
            }
        }
    }
    if (expanded && text != null) {
        HtmlPreviewDialog(lang, text, { copy() }, { expanded = false }, downloadAction = {
            MediaFileMenu(media, path)
        })
    }
}
