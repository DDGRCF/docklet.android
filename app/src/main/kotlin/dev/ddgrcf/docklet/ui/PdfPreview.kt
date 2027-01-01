package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// 只栅格化当前页。长边有固定像素上限，避免超大页面按纸张尺寸分配位图。
private fun renderPage(context: Context, source: AttachmentSource, index: Int, edge: Int): Pair<Int, ImageBitmap> {
    checkNotNull(context.contentResolver.openFileDescriptor(source.uri, "r")).use { descriptor ->
        PdfRenderer(descriptor).use { pdf ->
            // 同一 URI 可能已被等长文件覆盖，只由当前页面持有渲染结果。
            pdf.openPage(index).use { page ->
                val scale = edge.toDouble() / maxOf(page.width, page.height)
                val bitmap = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1),
                    (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return pdf.pageCount to bitmap.asImageBitmap()
            }
        }
    }
}

internal fun clampPdfPan(pan: Offset, zoom: Float, viewport: IntSize, page: IntSize): Offset {
    if (zoom <= 1f || viewport.width <= 0 || viewport.height <= 0) return Offset.Zero
    val fit = minOf(viewport.width.toFloat() / page.width, viewport.height.toFloat() / page.height)
    fun clamp(value: Float, pixels: Int, available: Int): Float {
        val limit = (pixels * fit * zoom - available) / 2f
        return if (limit > 0f) value.coerceIn(-limit, limit) else 0f
    }
    return Offset(clamp(pan.x, page.width, viewport.width), clamp(pan.y, page.height, viewport.height))
}

@Composable
internal fun PdfPreview(source: AttachmentSource, dismiss: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val notifyUser = rememberSessionNotice()
    var page by remember(source) { mutableIntStateOf(0) }
    var count by remember(source) { mutableIntStateOf(0) }
    var failed by remember(source, page) { mutableStateOf(false) }
    val image by produceState<ImageBitmap?>(null, source, page) {
        value = null
        try {
            val (total, bitmap) = withContext(Dispatchers.IO) { renderPage(context, source, page, 1920) }
            count = total
            value = bitmap
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            failed = true
        }
    }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        SessionNoticeLayer {
            val colors = MaterialTheme.colorScheme
            val extras = DockletThemeExtras.colors
            Surface(Modifier.fillMaxSize(), color = colors.background) {
                Column(Modifier.systemBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton({
                            DockletHaptics.tick(view)
                            dismiss()
                        }) {
                            Icon(
                                Icons.Rounded.Close,
                                tr(R.string.docklet_close_preview),
                                tint = colors.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = source.name,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        AttachmentMenu(source)
                    }
                    HairlineDivider()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(colors.surfaceContainerLow)
                            .clipToBounds(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val rendered = image
                        when {
                            failed -> EmptyStateView(
                                icon = DocumentIcon,
                                title = source.name,
                                subtitle = tr(R.string.docklet_cannot_preview_open_in_another_app),
                                actionLabel = tr(R.string.docklet_open_with),
                                onAction = {
                                    DockletHaptics.click(view)
                                    source.external(context)?.let { notifyUser(it) }
                                },
                            )
                            rendered == null -> CircularProgressIndicator()
                            else -> {
                                val pageSize = IntSize(rendered.width, rendered.height)
                                var viewport by remember { mutableStateOf(IntSize.Zero) }
                                var scale by remember(page) { mutableFloatStateOf(1f) }
                                var offset by remember(page) { mutableStateOf(Offset.Zero) }
                                val transform = rememberTransformableState { zoom, pan, _ ->
                                    scale = (scale * zoom).coerceIn(1f, 5f)
                                    offset = clampPdfPan(offset + pan, scale, viewport, pageSize)
                                }
                                Image(
                                    bitmap = rendered,
                                    contentDescription = tr(R.string.docklet_page, page + 1),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(12.dp)
                                        .onSizeChanged {
                                            viewport = it
                                            offset = clampPdfPan(offset, scale, it, pageSize)
                                        }
                                        .pointerInput(page) {
                                            detectTapGestures(onDoubleTap = {
                                                DockletHaptics.tick(view)
                                                if (scale > 1.05f) {
                                                    scale = 1f
                                                    offset = Offset.Zero
                                                } else {
                                                    scale = 2.25f
                                                }
                                            })
                                        }
                                        .transformable(transform)
                                        .graphicsLayer {
                                            scaleX = scale
                                            scaleY = scale
                                            translationX = offset.x
                                            translationY = offset.y
                                        },
                                )
                                if (scale > 1.05f || offset != Offset.Zero) {
                                    Surface(
                                        onClick = {
                                            DockletHaptics.tick(view)
                                            scale = 1f
                                            offset = Offset.Zero
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = colors.surface.copy(alpha = 0.92f),
                                        border = BorderStroke(0.5.dp, extras.hairline),
                                        shadowElevation = 2.dp,
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(14.dp),
                                    ) {
                                        Text(
                                            text = "${(scale * 100).roundToInt()}%",
                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                            color = colors.onSurface,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (count > 1) {
                        HairlineDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = {
                                    DockletHaptics.tick(view)
                                    page--
                                },
                                enabled = page > 0,
                            ) { Text(tr(R.string.docklet_previous_page)) }
                            Text(
                                text = "${page + 1} / $count",
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                                color = colors.onSurfaceVariant,
                            )
                            TextButton(
                                onClick = {
                                    DockletHaptics.tick(view)
                                    page++
                                },
                                enabled = page + 1 < count,
                            ) { Text(tr(R.string.docklet_next_page)) }
                        }
                    }
                }
            }
        }
    }
}
