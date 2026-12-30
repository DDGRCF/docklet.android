package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.data.hostLeaf
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import java.io.File

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ddgrcf.docklet.core.store.SessionEntity
import dev.ddgrcf.docklet.data.UiPart
import dev.ddgrcf.docklet.proto.v1.ToolInfo
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Composable
private fun PreviewCaption(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    detail: String?,
    overflow: TextOverflow,
    modifier: Modifier = Modifier,
    overMedia: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val hairline = DockletThemeExtras.colors.hairline
    val bg = if (overMedia) Color(0xAD25272B) else colors.onSurface.copy(alpha = 0.055f)
    val iconTint = if (overMedia) Color.White.copy(alpha = 0.88f) else colors.onSurfaceVariant
    val textTint = if (overMedia) Color.White else colors.onSurface
    val detailTint = if (overMedia) Color.White else colors.onSurfaceVariant
    Row(
        modifier
            .fillMaxWidth()
            .background(bg)
            .then(
                if (overMedia) Modifier else Modifier.drawBehind {
                    drawLine(
                        color = hairline,
                        start = Offset.Zero,
                        end = Offset(size.width, 0f),
                        strokeWidth = 0.5.dp.toPx(),
                    )
                },
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, Modifier.size(15.dp), tint = iconTint)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = textTint,
            maxLines = 1, overflow = overflow)
        if (detail != null) Text(detail, style = MaterialTheme.typography.labelSmall, color = detailTint, maxLines = 1)
    }
}

// 预览与占位共用消息里的宽高，解码完成或缩略图换成原图时不挤动后面的段落。
private fun imagePreviewBounds(media: UiPart.Media): Modifier {
    val ratio = if (media.width > 0 && media.height > 0) media.height.toFloat() / media.width else 9f / 16f
    return Modifier.fillMaxWidth().heightIn(min = 88.dp, max = 260.dp).layout { measurable, constraints ->
        val height = (constraints.maxWidth * ratio).toInt().coerceIn(constraints.minHeight, constraints.maxHeight)
        val child = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
        layout(child.width, child.height) { child.placeRelative(0, 0) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MediaPartCard(
    media: UiPart.Media,
    resolvedPath: String?,
    downloadProgress: Pair<Long, Long>? = null,
    downloadError: String? = null,
    downloadSpeed: Long = 0L,
    onDismissDownloadError: () -> Unit = {},
    onMediaSaved: (String, String, String) -> Unit = { _, _, _ -> },
    onAutoFetch: () -> Unit,
    onOpenImage: () -> Unit,
    onOpenVideo: () -> Unit,
    onOpenFile: () -> Unit = {},
    onCancelFileDownload: () -> Unit = {},
) {
    val notifyUser = rememberSessionNotice()
    val extras = DockletThemeExtras.colors

    val doc = remember(media.name, media.mimeType) { documentType(media.name, media.mimeType) }
    if (doc != null) {
        DocumentAttachment(media, doc, resolvedPath, downloadProgress != null, downloadError, onAutoFetch, onOpenFile)
        return
    }
    val labelOverflow = if (media.caption.isBlank()) TextOverflow.MiddleEllipsis else TextOverflow.Ellipsis
    when (media.cardKind) {
        "image" -> {
            val imageLabel = media.caption.ifBlank { media.name.ifBlank { tr(R.string.docklet_image) } }
            val mediaContext = LocalContext.current
            var visible by remember(media.mediaId) { mutableStateOf(false) }
            LaunchedEffect(media.mediaId, visible) {
                if (visible && resolvedPath == null && media.localUri == null &&
                    media.mediaId.isNotBlank() && downloadError == null && downloadProgress == null &&
                    (media.thumbnailB64.isNullOrBlank() || mediaContext.downloadOptions().getBoolean("original", false))
                ) onAutoFetch()
            }
            val widthPx = with(androidx.compose.ui.platform.LocalDensity.current) {
                androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp.roundToPx()
            }
            val previewSize = widthPx.coerceIn(480, 1080)
            val key = remember(resolvedPath, media.localUri, media.thumbnailB64, previewSize) {
                mediaBitmapCacheKey(resolvedPath, media.localUri, media.thumbnailB64, previewSize)
            }
            var previewBmp by remember(media.mediaId, key, media.localUri) {
                mutableStateOf(key?.let(RenderCaches::getBitmap)
                    ?: peekMediaBitmapCache(resolvedPath, media.localUri, media.thumbnailB64, 1080))
            }
            val embedded = resolvedPath == null && media.localUri == null && media.thumbnailB64.orEmpty().length in 1..65536
            val contentUri = media.localUri?.takeIf { resolvedPath == null && it.startsWith("content://") }
            LaunchedEffect(visible || embedded, key, contentUri) {
                if ((visible || embedded) && previewBmp == null && (key != null || contentUri != null)) {
                    previewBmp = withContext(imagePreviewDispatcher) {
                        contentUri?.let { decodeUriImage(mediaContext, Uri.parse(it), previewSize) }
                            ?: decodeMediaBitmap(resolvedPath, media.localUri, media.thumbnailB64, previewSize)
                    }
                }
            }
            val context = LocalContext.current
            val exportScope = rememberCoroutineScope()
            val session = LocalDownloads.current
            var showImageMenu by remember { mutableStateOf(false) }
            var pendingExport by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(resolvedPath) {
                val pending = pendingExport ?: return@LaunchedEffect
                val path = resolvedPath ?: return@LaunchedEffect
                if (!File(path).exists()) return@LaunchedEffect
                pendingExport = null
                val mime = inferMediaMime(media.name, media.mimeType)
                if (pending == "save") {
                    exportScope.launch {
                        val (msg, uri) = saveMediaToPublicStorageResult(
                            context, File(path), mime, media.name.ifBlank { "docklet-image" },
                        )
                        if (uri != null) {
                            onMediaSaved(msg, uri, mime)
                        } else {
                            notifyUser(msg)
                        }
                    }
                } else {
                    shareMediaFile(context, File(path), mime, media.name.ifBlank { tr(R.string.docklet_share_image) })
                        ?.let { notifyUser(it) }
                }
            }
            Column(
                modifier = Modifier.onVisibilityChanged(minDurationMs = 160L, minFractionVisible = 0.05f) { visible = it },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (previewBmp != null) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = imagePreviewBounds(media)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .combinedClickable(
                                    onClick = onOpenImage,
                                    onLongClick = { showImageMenu = true },
                                ),
                        ) {
                            InlineAnimation(media, resolvedPath, previewSize, imageLabel, visible) {
                                Image(
                                    bitmap = previewBmp!!,
                                    contentDescription = imageLabel,
                                    contentScale = if (media.width > 0 && media.height > 0) ContentScale.FillWidth else ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            val detail = when {
                                media.caption.isNotBlank() -> null
                                resolvedPath == null && media.localUri == null && !media.thumbnailB64.isNullOrBlank() -> tr(R.string.docklet_thumbnail)
                                media.sizeBytes > 0L -> formatByteSize(media.sizeBytes)
                                else -> null
                            }
                            PreviewCaption(AttachmentIcons.Image, imageLabel, detail, labelOverflow, Modifier.align(Alignment.BottomStart))
                        }
                        // The menu must be anchored to a Box wrapping only the button;
                        // as a child of the full-image Box it positioned from the image corner.
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd),
                        ) {
                            IconButton(
                                onClick = { showImageMenu = true },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.45f),
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = tr(R.string.docklet_more_actions),
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                            DropdownMenu(
                                expanded = showImageMenu,
                                onDismissRequest = { showImageMenu = false },
                                containerColor = MaterialTheme.colorScheme.surface,
                            ) {
                                val publicSave = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
                                if (publicSave || (session != null && media.mediaId.isNotBlank())) {
                                    DropdownMenuItem(
                                        text = { Text(if (publicSave) tr(R.string.docklet_save_to_gallery) else tr(R.string.docklet_download_to_app)) },
                                        onClick = {
                                            showImageMenu = false
                                            if (session != null && media.mediaId.isNotBlank()) {
                                                session.store.start(session.request(media))
                                                return@DropdownMenuItem
                                            }
                                            val path = resolvedPath
                                            if (path != null && File(path).exists()) {
                                                exportScope.launch {
                                                    val mime = inferMediaMime(media.name, media.mimeType)
                                                    val (msg, uri) = saveMediaToPublicStorageResult(
                                                        context, File(path), mime, media.name.ifBlank { "docklet-image" },
                                                    )
                                                    if (uri != null) {
                                                        onMediaSaved(msg, uri, mime)
                                                    } else {
                                                        notifyUser(msg)
                                                    }
                                                }
                                            } else {
                                                pendingExport = "save"
                                                onAutoFetch()
                                                notifyUser(tr(R.string.docklet_fetching_original_image_it_will_be))
                                            }
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(tr(R.string.docklet_share)) },
                                    onClick = {
                                        showImageMenu = false
                                        val path = resolvedPath
                                        if (path != null && File(path).exists()) {
                                            shareMediaFile(
                                                context, File(path),
                                                inferMediaMime(media.name, media.mimeType),
                                                media.name.ifBlank { tr(R.string.docklet_share_image) },
                                            )?.let { notifyUser(it) }
                                        } else {
                                            pendingExport = "share"
                                            onAutoFetch()
                                            notifyUser(tr(R.string.docklet_fetching_original_image_it_will_be_2))
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(tr(R.string.docklet_view_original)) },
                                    onClick = {
                                        showImageMenu = false
                                        onOpenImage()
                                    },
                                )
                            }
                        }
                    }
                } else {
                    val colors = MaterialTheme.colorScheme
                    val placeholderDetail = when {
                        media.caption.isNotBlank() -> null
                        media.sizeBytes > 0L -> formatByteSize(media.sizeBytes)
                        media.width > 0 && media.height > 0 -> "${media.width}×${media.height}"
                        else -> null
                    }
                    val imageBusy = downloadProgress != null || (
                        downloadError == null &&
                            resolvedPath == null &&
                            media.localUri == null &&
                            media.mediaId.isNotBlank() &&
                            visible
                        )
                    Surface(
                        onClick = onOpenImage,
                        modifier = imagePreviewBounds(media),
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surfaceContainerLow,
                        border = BorderStroke(0.5.dp, extras.hairline),
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(bottom = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = AttachmentIcons.Image,
                                    contentDescription = media.name.ifBlank { null },
                                    tint = colors.onSurfaceVariant.copy(alpha = 0.34f),
                                    modifier = Modifier.size(34.dp),
                                )
                                if (imageBusy) {
                                    Spacer(Modifier.height(8.dp))
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(15.dp),
                                        strokeWidth = 1.8.dp,
                                        color = colors.primary,
                                    )
                                } else if (downloadError != null) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = tr(R.string.docklet_failed_to_load_tap_to_retry),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            PreviewCaption(
                                icon = AttachmentIcons.Image,
                                label = imageLabel,
                                detail = placeholderDetail,
                                overflow = labelOverflow,
                                modifier = Modifier.align(Alignment.BottomStart),
                                overMedia = false,
                            )
                        }
                    }
                }
            }
        }
        "video" -> {
            val context = LocalContext.current
            val label = media.caption.ifBlank { media.name.ifBlank { tr(R.string.docklet_video) } }
            var visible by remember(media.mediaId) { mutableStateOf(false) }
            val posterKey = remember(resolvedPath, media.localUri, media.thumbnailB64) {
                videoPosterCacheKey(resolvedPath, media.localUri, media.thumbnailB64)
            }
            val smallClip = media.sizeBytes in 1..1048576L
            var poster by remember(posterKey) { mutableStateOf(posterKey?.let(RenderCaches::getBitmap)) }
            LaunchedEffect(visible, posterKey, media.mediaId) {
                if (!visible || poster != null) return@LaunchedEffect
                if (posterKey != null) {
                    poster = withContext(videoPosterDispatcher) {
                        decodeVideoPosterBitmap(context, resolvedPath, media.localUri, media.thumbnailB64)
                    }
                }
                if (poster == null && resolvedPath == null && media.localUri == null &&
                    smallClip && media.mediaId.isNotBlank() &&
                    downloadError == null && downloadProgress == null
                ) onAutoFetch()
            }
            val detail = when {
                media.durationMs > 0 -> formatDuration(media.durationMs)
                media.sizeBytes > 0 -> formatByteSize(media.sizeBytes)
                else -> null
            }
            Box(Modifier.fillMaxWidth().onVisibilityChanged(minDurationMs = 240L, minFractionVisible = 0.1f) { visible = it }) {
                Surface(
                    onClick = onOpenVideo,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = extras.terminalBg,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (media.thumbnailB64.isNullOrBlank() && media.localUri == null && !smallClip) Modifier.height(136.dp)
                                else Modifier.heightIn(max = 260.dp).aspectRatio(16f / 9f)
                            )
                            .background(
                                Brush.linearGradient(
                                    listOf(extras.terminalBg, extras.terminalBg.copy(alpha = 0.86f), Color(0xFF222630)),
                                ),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        poster?.let {
                            Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                        Box(
                            modifier = Modifier.padding(bottom = 18.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (poster == null && downloadProgress != null) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(54.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.58f), modifier = Modifier.size(48.dp)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.PlayArrow, tr(R.string.docklet_video_preview), Modifier.size(26.dp), tint = Color.White)
                                }
                            }
                        }
                        PreviewCaption(AttachmentIcons.Video, label, detail, labelOverflow, Modifier.align(Alignment.BottomStart))
                    }
                }
                if (LocalDownloads.current != null && media.mediaId.isNotBlank()) {
                    Surface(Modifier.align(Alignment.TopEnd).padding(6.dp), shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)) {
                        DownloadAction(media)
                    }
                }
            }
        }
        "audio" -> {
            val context = LocalContext.current
            val audioPath = resolvedPath ?: media.localUri?.takeIf { it.startsWith("/") }
            val audioUri = media.localUri?.takeIf { it.startsWith("content://") }?.let { Uri.parse(it) }
            val hasSource = !audioPath.isNullOrBlank() || audioUri != null
            var isPlaying by remember(media.mediaId) { mutableStateOf(false) }
            var pendingPlay by remember(media.mediaId) { mutableStateOf(false) }
            var totalMs by remember(media.mediaId) { mutableStateOf(media.durationMs) }
            var positionMs by remember(media.mediaId) { mutableStateOf(0L) }
            var player by remember(media.mediaId) { mutableStateOf<MediaPlayer?>(null) }

            var requested by remember(media.mediaId) { mutableStateOf(false) }
            LaunchedEffect(downloadError) {
                if (downloadError != null) pendingPlay = false
            }
            DisposableEffect(audioPath, audioUri, requested) {
                var created: MediaPlayer? = null
                if (requested && hasSource) {
                    runCatching {
                        val mp = MediaPlayer().also { created = it }.apply {
                            when {
                                !audioPath.isNullOrBlank() -> setDataSource(audioPath)
                                audioUri != null -> setDataSource(context, audioUri)
                            }
                            setOnPreparedListener { ready ->
                                val d = ready.duration.toLong()
                                if (d > 0L) totalMs = d
                                if (pendingPlay) {
                                    pendingPlay = false
                                    isPlaying = runCatching { ready.start() }.isSuccess
                                }
                            }
                            setOnCompletionListener {
                                isPlaying = false
                                positionMs = 0L
                            }
                            setOnErrorListener { _, _, _ ->
                                isPlaying = false
                                pendingPlay = false
                                requested = false
                                true
                            }
                            prepareAsync()
                        }
                        player = mp
                    }.onFailure {
                        requested = false
                        pendingPlay = false
                        isPlaying = false
                    }
                }
                onDispose {
                    isPlaying = false
                    player = null
                    runCatching {
                        created?.stop()
                    }
                    runCatching {
                        created?.release()
                    }
                }
            }

            LaunchedEffect(isPlaying, player) {
                while (isPlaying) {
                    delay(150L)
                    val mp = player ?: break
                    val active = runCatching { mp.isPlaying }.getOrDefault(false)
                    val cur = runCatching { mp.currentPosition.toLong() }.getOrDefault(positionMs)
                    positionMs = cur
                    if (!active && cur >= totalMs && totalMs > 0L) {
                        isPlaying = false
                    }
                }
            }

            val progress = if (totalMs > 0L) (positionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f) else 0f

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(
                    modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable {
                                if (pendingPlay) return@clickable
                                if (player == null) {
                                    requested = true
                                    pendingPlay = true
                                    if (!hasSource) onAutoFetch()
                                    return@clickable
                                }
                                val mp = player ?: return@clickable
                                if (isPlaying) {
                                    runCatching { mp.pause() }
                                    isPlaying = false
                                } else {
                                    isPlaying = runCatching { mp.start() }.isSuccess
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (pendingPlay) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isPlaying) tr(R.string.docklet_pause_audio) else tr(R.string.docklet_play_audio),
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = media.caption.ifBlank { media.name.ifBlank { tr(R.string.docklet_voice) } },
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = labelOverflow,
                        )
                        if (isPlaying) player?.let { PlaybackSpeed(it, MaterialTheme.colorScheme.primary) }
                        AudioWaveformBars(
                            accent = MaterialTheme.colorScheme.primary,
                            track = MaterialTheme.colorScheme.surfaceContainerHighest,
                            active = isPlaying,
                            progress = progress,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(14.dp),
                        )
                    }
                    DownloadAction(media)
                    Text(
                        text = when {
                            isPlaying && totalMs > 0L -> "${formatDuration(positionMs)} / ${formatDuration(totalMs)}"
                            totalMs > 0L -> formatDuration(totalMs)
                            else -> formatByteSize(media.sizeBytes)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        else -> FileAttachmentCard(
            media, resolvedPath, downloadProgress, downloadError, downloadSpeed,
            onOpenFile, onCancelFileDownload, onDismissDownloadError,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SessionAttachmentsSheet(
    attachments: List<SessionAttachmentEntry>,
    fetchedMediaPaths: Map<String, String>,
    initialDownloadKey: String? = null,
    onDownloadLocated: () -> Unit = {},
    onLocate: (SessionAttachmentEntry) -> Unit,
    onOpenMedia: (UiPart.Media) -> Unit,
    onDismiss: () -> Unit,
) {
    var downloads by rememberSaveable { mutableStateOf(initialDownloadKey != null) }
    var filterKind by rememberSaveable { mutableStateOf("all") }
    var query by rememberSaveable { mutableStateOf("") }
    val session = LocalDownloads.current
    val reversed = remember(attachments, query) {
        val term = query.trim()
        val newestFirst = attachments.asReversed()
        if (term.isEmpty()) newestFirst else newestFirst.filter {
            it.media.name.contains(term, true) || it.contextExcerpt.contains(term, true)
        }
    }
    val filtered = remember(reversed, filterKind) {
        if (filterKind == "all") reversed else reversed.filter { entry ->
            val kind = entry.media.cardKind
            if (filterKind == "file") kind != "image" && kind != "video" && kind != "audio"
            else kind == filterKind
        }
    }

    DockletSheet(onDismissRequest = onDismiss) {
        SessionNoticeLayer {
            val focus = LocalFocusManager.current
            LaunchedEffect(initialDownloadKey) {
                if (initialDownloadKey != null) {
                    focus.clearFocus()
                    downloads = true
                }
            }
            val showDownloads = session != null && downloads
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(560.dp)
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (showDownloads || attachments.isEmpty()) tr(R.string.docklet_attachment) else tr(R.string.docklet_attachments_2, attachments.size),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = tr(R.string.docklet_close))
                    }
                }

                SheetPages(
                    first = SheetPageTab(tr(R.string.docklet_this_session)),
                    second = SheetPageTab(tr(R.string.docklet_downloads)),
                    showSecond = showDownloads,
                    showTabs = session != null,
                    onSelect = { downloads = it },
                ) { downloadPage ->
                    if (downloadPage) {
                        DownloadList(initialDownloadKey, onDownloadLocated)
                        return@SheetPages
                    }
                    if (attachments.isNotEmpty()) {
                        DockletSearchField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = tr(R.string.docklet_search_filenames_or_messages),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        val filterOptions = listOf(
                            "all" to tr(R.string.docklet_all),
                            "image" to tr(R.string.docklet_image),
                            "video" to tr(R.string.docklet_video),
                            "audio" to tr(R.string.docklet_audio),
                            "file" to tr(R.string.docklet_file),
                        )
                        val candidates = remember(filtered, session) {
                            if (session == null) emptyList() else filtered.asSequence()
                                .map { it.media }.filter { it.mediaId.isNotBlank() }
                                .map(session::request).distinctBy { it.key }.toList()
                        }
                        val records = session?.store?.rows?.collectAsStateWithLifecycle()
                        val missing by remember(records, candidates) {
                            derivedStateOf {
                                val known = records?.value.orEmpty().mapTo(hashSetOf()) { it.key }
                                candidates.filterNot { it.key in known }
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (session != null && missing.isNotEmpty()) item {
                                TextButton(onClick = { missing.forEach(session.store::start) }) {
                                    Text(tr(R.string.docklet_download_unsaved_items, missing.size))
                                }
                            }
                            items(filterOptions, key = { it.first }) { (key, label) ->
                                FilterChip(
                                    selected = filterKind == key,
                                    onClick = { filterKind = key },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }

                    if (filtered.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = when {
                                    attachments.isEmpty() -> tr(R.string.docklet_no_attachments_in_the_loaded_conversation)
                                    query.isNotBlank() -> tr(R.string.docklet_no_matching_attachments)
                                    else -> tr(R.string.docklet_no_attachments_in_this_category)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(
                                filtered,
                                key = { idx, e -> "${e.turnKey}-${e.media.mediaId}-$idx" },
                            ) { _, entry ->
                                val media = entry.media
                                val kind = media.cardKind
                                val isImage = kind == "image"
                                val isVideo = kind == "video"
                                val isAudio = kind == "audio"
                                val icon = when {
                                    isImage -> AttachmentIcons.Image
                                    isVideo -> AttachmentIcons.Video
                                    isAudio -> AttachmentIcons.Audio
                                    isApkMedia(media.mimeType, media.name) -> Icons.Rounded.Android
                                    else -> DocumentIcon
                                }
                                val thumbPath = fetchedMediaPaths[media.mediaId]
                                val thumbBmp by produceState<ImageBitmap?>(
                                    initialValue = null,
                                    thumbPath,
                                    media.localUri,
                                    media.thumbnailB64,
                                    isImage,
                                ) {
                                    value = if (isImage) {
                                        withContext(imagePreviewDispatcher) {
                                            decodeMediaBitmap(thumbPath, media.localUri, media.thumbnailB64, maxDim = 256)
                                        }
                                    } else if (isVideo) {
                                        videoPosterCacheKey(thumbPath, media.localUri, media.thumbnailB64)?.let(RenderCaches::getBitmap)
                                    } else null
                                }

                                Surface(
                                    onClick = { onOpenMedia(media) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            modifier = Modifier.size(44.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                if (thumbBmp != null) {
                                                    Image(
                                                        bitmap = thumbBmp!!,
                                                        contentDescription = media.name,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = icon,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(22.dp),
                                                    )
                                                }
                                            }
                                        }

                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                text = media.name.ifBlank {
                                                    when {
                                                        isImage -> tr(R.string.docklet_image)
                                                        isVideo -> tr(R.string.docklet_video)
                                                        isAudio -> tr(R.string.docklet_voice)
                                                        else -> tr(R.string.docklet_file)
                                                    }
                                                },
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.MiddleEllipsis,
                                            )
                                            val meta = buildList {
                                                add(entry.senderLabel)
                                                if (media.sizeBytes > 0L) add(formatByteSize(media.sizeBytes))
                                                if (media.durationMs > 0L) add(formatDuration(media.durationMs))
                                            }.joinToString(" · ")
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (entry.contextExcerpt.isNotBlank()) {
                                                Text(
                                                    text = entry.contextExcerpt,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }

                                        if (session != null && media.mediaId.isNotBlank()) {
                                            DownloadAction(media)
                                        }
                                        IconButton(
                                            onClick = { onLocate(entry) },
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.MyLocation,
                                                contentDescription = tr(R.string.docklet_go_to_original_message),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AudioWaveformBars(
    accent: Color,
    track: Color,
    active: Boolean,
    progress: Float = 0.5f,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val heights = floatArrayOf(0.35f, 0.7f, 0.5f, 0.95f, 0.6f, 0.8f, 0.4f, 0.9f, 0.55f, 0.75f, 0.45f, 0.65f, 0.35f)
        val count = heights.size
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2.dp.toPx())
        heights.forEachIndexed { idx, ratio ->
            val h = size.height * ratio
            val x = idx * (barWidth + gap)
            val y = (size.height - h) / 2f
            val threshold = (idx + 1).toFloat() / count
            val barColor = if (active) {
                if (threshold <= progress + 0.04f) accent else track
            } else {
                if (progress > 0.01f && threshold <= progress + 0.04f) accent else track
            }
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, y),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

@Composable
internal fun VideoPlayerDialog(
    media: UiPart.Media,
    resolvedPath: String?,
    isLoading: Boolean,
    isDemo: Boolean,
    progress: Pair<Long, Long>?,
    downloadError: String?,
    onRetryDownload: () -> Unit,
    onDismiss: () -> Unit,
    fileActions: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val localPath = resolvedPath?.takeIf { it.isNotBlank() } ?: media.localUri?.takeIf { it.startsWith("/") }
    val source = remember(localPath, media.localUri) {
        localPath?.let { Uri.fromFile(File(it)) }
            ?: media.localUri?.takeIf { it.startsWith("content://") || it.startsWith("file://") }?.let(Uri::parse)
    }
    var attempt by remember(media.mediaId) { mutableStateOf(0) }
    var playbackError by remember(media.mediaId, source, attempt) { mutableStateOf<String?>(null) }
    var activePlayer by remember(media.mediaId, source, attempt) { mutableStateOf<MediaPlayer?>(null) }
    val bookmarks = remember { context.getSharedPreferences("video_positions", Context.MODE_PRIVATE) }
    val status = videoPreviewStatus(source != null, activePlayer != null, playbackError, isLoading, progress, downloadError, isDemo)

    LaunchedEffect(media.mediaId, source, attempt, activePlayer, playbackError) {
        if (source != null && activePlayer == null && playbackError == null) {
            delay(VIDEO_PREPARE_TIMEOUT_MS)
            if (activePlayer == null) playbackError = tr(R.string.docklet_timed_out_opening_video)
        }
    }

    val posterBmp by produceState<ImageBitmap?>(
        initialValue = null,
        localPath,
        media.localUri,
        media.thumbnailB64,
    ) {
        value = withContext(videoPosterDispatcher) {
            decodeVideoPosterBitmap(context, localPath, media.localUri, media.thumbnailB64)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        SessionNoticeLayer {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.96f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 72.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (source != null && playbackError == null) {
                        key(media.mediaId, source, attempt) {
                            AndroidView(
                                factory = { ctx ->
                                    VideoView(ctx).apply {
                                        setMediaController(MediaController(ctx))
                                        setOnPreparedListener { mp ->
                                            runCatching {
                                                val position = bookmarks.getInt(media.mediaId, 0)
                                                if (position in 1 until mp.duration - 2000) seekTo(position)
                                                start()
                                                activePlayer = mp
                                            }.onFailure { playbackError = tr(R.string.docklet_unable_to_start_playback) }
                                        }
                                        setOnErrorListener { _, _, _ ->
                                            activePlayer = null
                                            playbackError = tr(R.string.docklet_unable_to_play_video_check_the)
                                            true
                                        }
                                        runCatching { setVideoURI(source) }
                                            .onFailure { playbackError = tr(R.string.docklet_unable_to_open_video_file) }
                                    }
                                },
                                // 由 AndroidView 释放自己创建的实例，避免重组时停止新播放器。
                                onRelease = { view ->
                                    view.setOnPreparedListener(null)
                                    view.setOnErrorListener(null)
                                    if (activePlayer != null && media.mediaId.isNotBlank()) {
                                        runCatching {
                                            bookmarks.edit().putInt(media.mediaId, view.currentPosition).apply()
                                        }
                                    }
                                    view.setMediaController(null)
                                    runCatching { view.stopPlayback() }
                                },
                                update = {},
                                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)),
                            )
                        }
                    }

                    if (status != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (posterBmp != null) {
                                Image(
                                    bitmap = posterBmp!!,
                                    contentDescription = media.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.45f)),
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 20.dp),
                            ) {
                                if (status.busy && source == null) {
                                    TransferProgressBar(progress?.first ?: 0L, progress?.second ?: 0L,
                                        modifier = Modifier.width(200.dp), height = 4.dp)
                                } else if (status.busy) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.5.dp,
                                        color = Color.White,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                                Text(
                                    text = status.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White,
                                )
                                if (status.retry) {
                                    Button(
                                        onClick = {
                                            DockletHaptics.click(view)
                                            if (source == null) onRetryDownload() else attempt++
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                    ) { Text(tr(R.string.docklet_retry)) }
                                }
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.68f))
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = media.caption.ifBlank { media.name.ifBlank { tr(R.string.docklet_video_playback) } },
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = listOfNotNull(
                        media.name.takeIf { media.caption.isNotBlank() && it.isNotBlank() },
                        media.mimeType.ifBlank { null },
                        if (media.durationMs > 0) formatDuration(media.durationMs) else null,
                        if (media.sizeBytes > 0) formatByteSize(media.sizeBytes) else null,
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    activePlayer?.let { PlaybackSpeed(it, Color.White) }
                    if (!isLoading) {
                        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color.White) {
                            if (fileActions != null) fileActions() else MediaFileMenu(media, resolvedPath)
                        }
                    }
                    IconButton(
                        onClick = {
                            DockletHaptics.tick(view)
                            onDismiss()
                        },
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = tr(R.string.docklet_close_video), tint = Color.White)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun HandoverBottomSheet(
    sourceTool: String,
    sourceSessionId: String,
    sourceTitle: String,
    sourceCwd: String,
    availableTools: List<ToolInfo>,
    otherSessions: List<SessionEntity>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (targetTool: String, targetSid: String?, note: String, includeContext: Boolean) -> Unit,
) {
    val view = LocalView.current
    val selectableTools = remember(availableTools, otherSessions) {
        if (availableTools.isNotEmpty()) availableTools
        else otherSessions.map { it.tool }.distinct().map { ToolInfo(name = it, structured_history = true) }
    }
    var selectedTool by remember(sourceTool, selectableTools) {
        mutableStateOf(
            selectableTools.firstOrNull { !it.name.equals(sourceTool, ignoreCase = true) }?.name
                ?: selectableTools.firstOrNull()?.name.orEmpty(),
        )
    }
    var selectedTargetSid by remember { mutableStateOf<String?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    var includeContext by rememberSaveable { mutableStateOf(false) }
    val extras = DockletThemeExtras.colors

    DockletSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(tr(R.string.docklet_hand_off_to_another_agent_on), style = MaterialTheme.typography.titleLarge)

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.5.dp, extras.hairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = tr(R.string.docklet_source_session),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ToolIcon(tool = sourceTool, size = 22.dp, contentDescription = null)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = sourceTitle.ifBlank { ToolVisuals.label(sourceTool) },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = listOfNotNull(
                                    ToolVisuals.label(sourceTool),
                                    sourceSessionId.takeIf { it.isNotBlank() }?.take(8),
                                    sourceCwd.takeIf { it.isNotBlank() },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            if (selectableTools.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = tr(R.string.docklet_create_session_in_same_directory),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(selectableTools, key = { it.name }) { t ->
                            val isSelected = selectedTargetSid == null && selectedTool.equals(t.name, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedTargetSid = null
                                    selectedTool = t.name
                                },
                                label = { Text(ToolVisuals.label(t.name)) },
                                leadingIcon = { ToolIcon(tool = t.name, size = 18.dp, contentDescription = null) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            )
                        }
                    }
                }
            }

            if (otherSessions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = tr(R.string.docklet_inject_into_running_session),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(otherSessions, key = { it.sid }) { sess ->
                            val isSelected = selectedTargetSid == sess.sid
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    if (isSelected) {
                                        selectedTargetSid = null
                                    } else {
                                        selectedTargetSid = sess.sid
                                        selectedTool = sess.tool
                                    }
                                },
                                label = {
                                    val title = sess.title?.takeIf { it.isNotBlank() }?.take(24) ?: tr(R.string.docklet_untitled_session)
                                    Column {
                                        Text(
                                            text = "${ToolVisuals.label(sess.tool)} · $title",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = listOfNotNull(
                                                sess.cwd.takeIf { it.isNotBlank() }?.hostLeaf(),
                                                sess.sid.take(6),
                                            ).joinToString(" · "),
                                            style = MaterialTheme.typography.labelSmall
                                                .copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                },
                                leadingIcon = { ToolIcon(tool = sess.tool, size = 18.dp, contentDescription = null) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            )
                        }
                    }
                }
            }

            val targetSession = otherSessions.firstOrNull { it.sid == selectedTargetSid }
            if (selectedTool.isNotBlank()) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.size(26.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowDownward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = tr(R.string.docklet_hand_off_to),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ToolIcon(tool = selectedTool, size = 22.dp, contentDescription = null)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (targetSession != null) {
                                        val targetDesc = targetSession.title?.takeIf { it.isNotBlank() }
                                            ?: targetSession.sid.take(8)
                                        "${ToolVisuals.label(selectedTool)} · $targetDesc"
                                    } else {
                                        tr(R.string.docklet_new_session, ToolVisuals.label(selectedTool))
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (targetSession != null) {
                                        listOfNotNull(
                                            targetSession.sid.take(8),
                                            targetSession.cwd.takeIf { it.isNotBlank() },
                                        ).joinToString(" · ")
                                    } else {
                                        sourceCwd.ifBlank { tr(R.string.docklet_same_workspace) }
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            HandoverContextChip(tr(R.string.docklet_source_agent))
                            HandoverContextChip("SID")
                            HandoverContextChip(tr(R.string.docklet_workspace))
                            if (includeContext) {
                                HandoverContextChip(tr(R.string.docklet_recent_conversation_context), highlighted = true)
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                modifier = Modifier.fillMaxWidth().sessionEditor(keepVisible = true),
                label = { Text(tr(R.string.docklet_handoff_content_and_instructions)) },
                placeholder = { Text(tr(R.string.docklet_current_progress_next_steps_or_files)) },
                minLines = 2,
                maxLines = 5,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable {
                        DockletHaptics.tick(view)
                        includeContext = !includeContext
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(tr(R.string.docklet_include_recent_conversation_context), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = if (includeContext) tr(R.string.docklet_include_up_to_6_recent_messages) else tr(R.string.docklet_when_disabled_only_source_information_and),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = includeContext,
                    onCheckedChange = {
                        DockletHaptics.tick(view)
                        includeContext = it
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(tr(R.string.docklet_cancel))
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onSubmit(selectedTool, selectedTargetSid, note.trim(), includeContext) },
                    enabled = !busy && selectedTool.isNotBlank() && (note.isNotBlank() || includeContext),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        if (selectedTool.isNotBlank()) tr(R.string.docklet_hand_off_to_2, ToolVisuals.label(selectedTool)) else tr(R.string.docklet_confirm_handoff),
                    )
                }
            }
        }
    }
}

@Composable
private fun HandoverContextChip(
    label: String,
    highlighted: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlighted) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
internal fun MediaLightboxDialog(
    onNavigate: (Int) -> Unit = {},
    media: UiPart.Media,
    resolvedPath: String?,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    fileActions: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val view = LocalView.current
    var paused by rememberSaveable(media.mediaId, media.localUri) { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 4f)
        offset = if (scale > 1f) offset + panChange else Offset.Zero
    }
    val fullBmp by produceState<ImageBitmap?>(
        initialValue = null,
        resolvedPath,
        media.localUri,
        media.thumbnailB64,
    ) {
        value = withContext(Dispatchers.IO) {
            val uri = media.localUri
            if (resolvedPath == null && uri != null && uri.startsWith("content://")) {
                decodeUriImage(context, Uri.parse(uri), 2048)
            } else decodeMediaBitmap(resolvedPath, uri, media.thumbnailB64, maxDim = 2048)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val animation = rememberMediaAnimation(media, resolvedPath, 2048, inline = false)
        SessionNoticeLayer {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.95f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 72.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = {
                                scale = if (scale > 1f) 1f else 2.5f
                                offset = Offset.Zero
                            })
                        }
                        .pointerInput(scale == 1f) {
                            if (scale == 1f) {
                                var drag = Offset.Zero
                                detectDragGestures(
                                    onDragStart = { drag = Offset.Zero },
                                    onDragEnd = {
                                        if (kotlin.math.abs(drag.x) > kotlin.math.abs(drag.y)) {
                                            if (kotlin.math.abs(drag.x) > 72.dp.toPx()) onNavigate(if (drag.x < 0) 1 else -1)
                                        } else if (drag.y > 100.dp.toPx()) onDismiss()
                                    },
                                ) { change, delta -> if (change.pressed) drag += delta }
                            }
                        }
                        .transformable(state = transformState, canPan = { scale > 1f }),
                    contentAlignment = Alignment.Center,
                ) {
                    if (animation != null) {
                        AnimationView(animation, media.name, playing = !paused,
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)))
                    } else if (fullBmp != null) {
                        Image(
                            bitmap = fullBmp!!,
                            contentDescription = media.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(12.dp)),
                        )
                    } else {
                        Icon(
                            imageVector = AttachmentIcons.Image,
                            contentDescription = media.name,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(72.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.68f))
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = media.caption.ifBlank { media.name.ifBlank { tr(R.string.docklet_image_preview) } },
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = listOfNotNull(
                            media.name.takeIf { media.caption.isNotBlank() && it.isNotBlank() },
                            media.mimeType.ifBlank { null },
                            if (media.width > 0 && media.height > 0) "${media.width}×${media.height}" else null,
                            if (media.sizeBytes > 0) formatByteSize(media.sizeBytes) else null,
                            if (resolvedPath != null) tr(R.string.docklet_original_image_decrypted) else if (isLoading) tr(R.string.docklet_fetching_original_image) else tr(R.string.docklet_pinch_to_zoom),
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFCBD5E1),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isLoading && animation == null) {
                        CircularProgressIndicator(
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .size(20.dp),
                        )
                    } else if (animation != null) {
                        IconButton(
                            onClick = {
                                DockletHaptics.tick(view)
                                paused = !paused
                            },
                            modifier = Modifier.testTag("animation_playback"),
                        ) {
                            Icon(
                                if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                tr(if (paused) R.string.docklet_resume else R.string.docklet_pause),
                                tint = Color.White,
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (!isLoading) {
                        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color.White) {
                            if (fileActions != null) fileActions() else MediaFileMenu(media, resolvedPath)
                        }
                    }
                    IconButton(
                        onClick = {
                            DockletHaptics.tick(view)
                            onDismiss()
                        },
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = tr(R.string.docklet_close_preview), tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaybackSpeed(player: MediaPlayer, color: Color) {
    var rate by remember(player) { mutableStateOf(1f) }
    val notifyUser = rememberSessionNotice()
    val view = LocalView.current
    TextButton(onClick = {
        DockletHaptics.tick(view)
        val next = when (rate) { 1f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2f; else -> 1f }
        runCatching {
            val playing = player.isPlaying
            player.playbackParams = player.playbackParams.setSpeed(next)
            if (!playing) player.pause()
            rate = next
        }.onFailure { notifyUser(tr(R.string.docklet_playback_speed_is_not_supported_on)) }
    }) { Text("${rate}×", color = color, style = MaterialTheme.typography.labelLarge) }
}
