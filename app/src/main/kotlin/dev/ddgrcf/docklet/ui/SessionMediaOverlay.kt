package dev.ddgrcf.docklet.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import dev.ddgrcf.docklet.data.UiPart
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 附件列表和媒体预览互斥。保存选择，下载状态始终从当前会话读取。 */
@Serializable
internal sealed interface SessionMediaOverlay {
    @Serializable
    data class Attachments(val downloadKey: String? = null) : SessionMediaOverlay

    @Serializable
    data class Preview(val media: UiPart.Media) : SessionMediaOverlay
}

private val overlaySaver = Saver<SessionMediaOverlay?, String>(
    save = { Json.encodeToString(it) },
    restore = { raw -> runCatching { Json.decodeFromString<SessionMediaOverlay?>(raw) }.getOrNull() },
)

@Composable
internal fun rememberSessionMediaOverlay(sessionId: String) =
    rememberSaveable(sessionId, stateSaver = overlaySaver) { mutableStateOf<SessionMediaOverlay?>(null) }

@Composable
internal fun SessionMediaDialogs(
    overlay: SessionMediaOverlay?,
    attachments: List<SessionAttachmentEntry>,
    downloads: MediaDownloadsUi,
    isDemo: Boolean,
    request: (UiPart.Media) -> Unit,
    openFile: (UiPart.Media) -> Unit,
    preview: (UiPart.Media) -> Unit,
    show: (SessionMediaOverlay?) -> Unit,
    locate: (Int, String) -> Unit,
) {
    when (overlay) {
        null -> return
        is SessionMediaOverlay.Attachments -> SessionAttachmentsSheet(
            attachments = attachments,
            initialDownloadKey = overlay.downloadKey,
            onDownloadLocated = { show(SessionMediaOverlay.Attachments()) },
            fetchedMediaPaths = downloads.paths,
            onLocate = { entry ->
                show(null)
                locate(entry.turnIndex, entry.media.mediaId)
            },
            onOpenMedia = { media ->
                show(null)
                if (documentType(media.name, media.mimeType) != null) openFile(media) else when (media.cardKind) {
                    "image", "video" -> preview(media)
                    "audio" -> {
                        request(media)
                        val index = attachments.firstOrNull { it.media.mediaId == media.mediaId }?.turnIndex ?: 0
                        locate(index, media.mediaId)
                    }
                    else -> openFile(media)
                }
            },
            onDismiss = { show(null) },
        )
        is SessionMediaOverlay.Preview -> {
            val media = overlay.media
            val path = downloads.paths[media.mediaId]
            val loading = media.mediaId in downloads.loading
            if (media.cardKind == "video") {
                VideoPlayerDialog(
                    media = media,
                    resolvedPath = path,
                    isLoading = loading,
                    isDemo = isDemo,
                    progress = downloads.progress[media.mediaId],
                    downloadError = downloads.errors[media.mediaId],
                    onRetryDownload = { request(media) },
                    onDismiss = { show(null) },
                )
            } else {
                val gallery = remember(attachments) {
                    attachments.map { it.media }.filter { it.cardKind == "image" }.distinctBy { it.mediaId }
                }
                key(media.mediaId) {
                    MediaLightboxDialog(
                        onNavigate = { delta ->
                            val index = gallery.indexOfFirst { it.mediaId == media.mediaId }
                            if (index >= 0) gallery.getOrNull(index + delta)?.let(preview)
                        },
                        media = media,
                        resolvedPath = path,
                        isLoading = loading,
                        onDismiss = { show(null) },
                    )
                }
            }
        }
    }
}
