package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import dev.ddgrcf.docklet.data.UiPart
import dev.ddgrcf.docklet.vm.MAX_PREVIEW_BYTES
import dev.ddgrcf.docklet.vm.WorkspaceFileViewerUi
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.*

// Content providers may not know the length. Never rely on available() or allocate from metadata.
internal fun readPreviewBytes(input: InputStream, limit: Int = MAX_PREVIEW_BYTES): ByteArray? {
    val buffer = ByteArray(16384)
    val bytes = ByteArrayOutputStream()
    while (true) {
        val count = input.read(buffer, 0, minOf(buffer.size, limit - bytes.size() + 1))
        if (count < 0) break
        if (count == 0 || bytes.size() + count > limit) return null
        bytes.write(buffer, 0, count)
    }
    return bytes.toByteArray().takeIf { it.isNotEmpty() && 0.toByte() !in it }
}

internal data class AttachmentSource(val uri: Uri, val name: String, val mime: String, val localFile: File? = null) {
    val type = inferMediaMime(name, mime)
    val kind = previewKind(name, type)
    val language = documentType(name, type)

    fun external(context: Context): String? = if (kind == PreviewKind.INSTALL) {
        openOrInstallMediaUri(context, uri, type, name)
    } else openWithFallback(context, uri, type, chooseApp = true)

    fun share(context: Context): String? = runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = this@AttachmentSource.type
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, tr(R.string.docklet_share_file)))
        null
    }.getOrElse { tr(R.string.docklet_could_not_share_check_the_file) }
}

internal fun localAttachment(context: Context, file: File, name: String, mime: String): AttachmentSource? =
    runCatching {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        AttachmentSource(uri, name.ifBlank { file.name }, mime, file)
    }.getOrNull()

@Composable
internal fun MediaFileMenu(media: UiPart.Media, path: String?) {
    val context = LocalContext.current
    val local = remember(media, path) {
        (path ?: media.localUri?.takeIf { it.startsWith("/") })?.let { localAttachment(context, File(it), media.name, media.mimeType) }
    }
    if (local != null) AttachmentMenu(local) else DownloadAction(media)
}

@Composable
private fun rememberSaveAs(source: AttachmentSource): () -> Unit {
    val context = LocalContext.current
    val notify = rememberSessionNotice()
    val scope = rememberCoroutineScope()
    val create = rememberLauncherForActivityResult(remember(source.type) {
        ActivityResultContracts.CreateDocument(source.type)
    }) { dest ->
        if (dest == null || dest == source.uri) return@rememberLauncherForActivityResult
        scope.launch {
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    checkNotNull(context.contentResolver.openInputStream(source.uri)).use { input ->
                        checkNotNull(context.contentResolver.openOutputStream(dest)).use { output ->
                            input.copyTo(output)
                            true
                        }
                    }
                }.getOrDefault(false)
            }
            notify(if (success) tr(R.string.docklet_saved) else tr(R.string.docklet_could_not_save_check_the_file))
        }
    }
    return {
        runCatching { create.launch(safeDisplayName(source.name)) }
            .onFailure { notify(tr(R.string.docklet_could_not_select_a_save_location)) }
    }
}

@Composable
internal fun AttachmentMenu(source: AttachmentSource) {
    var show by remember(source) { mutableStateOf(false) }
    val context = LocalContext.current
    val notify = rememberSessionNotice()
    val save = rememberSaveAs(source)
    Box {
        IconButton({ show = true }) { Icon(Icons.Rounded.MoreVert, tr(R.string.docklet_more_file_actions)) }
        DropdownMenu(
            expanded = show, onDismissRequest = { show = false },
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            DropdownMenuItem(text = { Text(tr(R.string.docklet_save_as)) }, onClick = {
                show = false
                save()
            })
            DropdownMenuItem(text = { Text(tr(R.string.docklet_share)) }, onClick = { show = false; source.share(context)?.let(notify) })
            DropdownMenuItem(text = { Text(tr(R.string.docklet_open_with)) }, onClick = { show = false; source.external(context)?.let(notify) })
        }
    }
}

/** 系统选择器没有可靠的“无处理程序”回调。用户取消或没有适用应用时仍能另存或分享。 */
@Composable
internal fun FileHandoff(source: AttachmentSource, dismiss: () -> Unit, launchChooser: Boolean = false) {
    val context = LocalContext.current
    val view = LocalView.current
    val notify = rememberSessionNotice()
    val save = rememberSaveAs(source)
    var offered by androidx.compose.runtime.saveable.rememberSaveable(source.uri) { mutableStateOf(false) }
    val open = { source.external(context)?.let(notify) }
    if (launchChooser && !offered) LaunchedEffect(source) {
        offered = true
        open()
    }
    AlertDialog(
        containerColor = MaterialTheme.colorScheme.surface,
        onDismissRequest = dismiss,
        title = {
            Text(
                text = source.name,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = tr(R.string.docklet_preview_not_supported_inline),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                val actions = listOf(
                    Triple(Icons.AutoMirrored.Rounded.OpenInNew, tr(R.string.docklet_open_with)) { open() },
                    Triple(Icons.Rounded.Download, tr(R.string.docklet_save_as)) { save() },
                    Triple(Icons.Rounded.Share, tr(R.string.docklet_share)) { source.share(context)?.let(notify); Unit },
                )
                actions.forEach { (icon, label, action) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                DockletHaptics.tick(view)
                                action()
                            }
                            .defaultMinSize(minHeight = 44.dp)
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                DockletHaptics.tick(view)
                dismiss()
            }) { Text(tr(R.string.docklet_close)) }
        },
    )
}

@Composable
internal fun AttachmentPreview(source: AttachmentSource, dismiss: () -> Unit) = key(source) {
    val context = LocalContext.current
    val notify = rememberSessionNotice()
    val media = remember(source) {
        UiPart.Media("", source.kind.name.lowercase(), source.type, source.name, localUri = source.uri.toString())
    }
    val actions: @Composable () -> Unit = { AttachmentMenu(source) }
    when (source.kind) {
        PreviewKind.EXTERNAL -> FileHandoff(source, dismiss, launchChooser = true)
        PreviewKind.ZIP, PreviewKind.SQLITE -> DataFilePreview(source, dismiss)
        PreviewKind.INSTALL -> LaunchedEffect(source) {
            source.external(context)?.let(notify)
            dismiss()
        }
        PreviewKind.PDF -> PdfPreview(source, dismiss)
        PreviewKind.IMAGE -> MediaLightboxDialog(media = media, resolvedPath = null, isLoading = false,
            onDismiss = dismiss, fileActions = actions)
        PreviewKind.VIDEO -> VideoPlayerDialog(media, null, false, false, null, null, {}, dismiss, fileActions = actions)
        PreviewKind.AUDIO -> AlertDialog(
            containerColor = MaterialTheme.colorScheme.surface,
            onDismissRequest = dismiss, confirmButton = { TextButton(dismiss) { Text(tr(R.string.docklet_close)) } },
            dismissButton = actions,
            text = { MediaPartCard(media, null, onAutoFetch = {}, onOpenImage = {}, onOpenVideo = {}) },
        )
        PreviewKind.TEXT, PreviewKind.DOCUMENT -> {
            val clipboard = LocalClipboardManager.current
            var unavailable by remember { mutableStateOf(false) }
            var bytes by remember { mutableStateOf<ByteArray?>(null) }
            var text by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(source) {
                val data = withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.openInputStream(source.uri)?.use { readPreviewBytes(it) } }.getOrNull()
                }
                if (data == null) {
                    notify(tr(R.string.docklet_empty_binary_or_larger_than_2))
                    unavailable = true
                } else if (source.kind == PreviewKind.DOCUMENT) {
                    text = withContext(Dispatchers.Default) { data.decodeToString() }
                } else bytes = data
            }
            val code = text
            val data = bytes
            when {
                unavailable -> FileHandoff(source, dismiss)
                code != null && source.language != null -> HtmlPreviewDialog(
                    lang = source.language, code = code,
                    onCopy = { clipboard.setText(AnnotatedString(code)); notify(tr(R.string.docklet_source_copied)) },
                    onDismiss = dismiss, downloadAction = actions,
                )
                data != null -> WorkspaceFileViewerDialog(
                    state = WorkspaceFileViewerUi(visible = true, relPath = source.name, data = data, totalSize = data.size.toLong()),
                    onClose = dismiss, onLoadMore = {}, onRetry = {}, fileActions = actions,
                )
                else -> {
                    var waiting by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) { delay(250); waiting = true }
                    if (waiting) androidx.compose.ui.window.Dialog(onDismissRequest = dismiss) {
                        CircularProgressIndicator(Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}
