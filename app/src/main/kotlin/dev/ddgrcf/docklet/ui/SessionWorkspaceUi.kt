package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.ui.runtime.WorkspaceContextSheet
import androidx.compose.runtime.Composable
import dev.ddgrcf.docklet.vm.FileDownloadUi
import dev.ddgrcf.docklet.vm.WorkspaceFileBrowserUi
import dev.ddgrcf.docklet.vm.WorkspaceFileViewerUi

/** 工程面板与聊天文件链接共享同一个浏览器和下载状态。 */
data class SessionWorkspaceUi(
    val onRefreshWorkspaceContext: (Boolean) -> Unit = {},
    val fileBrowser: WorkspaceFileBrowserUi = WorkspaceFileBrowserUi(),
    val fileViewer: WorkspaceFileViewerUi = WorkspaceFileViewerUi(),
    val onOpenFileBrowser: () -> Unit = {},
    val onToggleDir: (String) -> Unit = {},
    val onRetryDir: (String) -> Unit = {},
    val onReloadFileBrowser: () -> Unit = {},
    val onCollapseLastDir: () -> Boolean = { false },
    val onOpenWorkspaceFile: (String) -> Unit = {},
    val onDownloadWorkspaceFile: (String) -> Unit = {},
    val fileDownloads: Map<String, FileDownloadUi> = emptyMap(),
    val onLoadMoreFile: () -> Unit = {},
    val onCloseFileViewer: () -> Unit = {},
    val onCancelWorkspaceDownload: (String) -> Unit = {},
    val onDismissFileDownloadError: (String) -> Unit = {},
    val onOpenDownloadedFile: (String) -> Unit = {},
)

@Composable
internal fun SessionWorkspaceUi.WorkspaceOverlays(
    initialTab: String?,
    workspaceContext: dev.ddgrcf.docklet.vm.WorkspaceContextUi?,
    workspaceCwd: String,
    workspaceContextLoading: Boolean,
    onMediaSavedToPublic: (String, String, String) -> Unit,
    insert: (String) -> Unit,
    dismiss: () -> Unit,
) {
    if (initialTab != null) {
        WorkspaceContextSheet(
            workspaceContext = workspaceContext ?: dev.ddgrcf.docklet.vm.WorkspaceContextUi(cwd = workspaceCwd),
            loading = workspaceContextLoading,
            initialTab = initialTab,
            onRefresh = onRefreshWorkspaceContext,
            onAttachDiffSummary = {
                val snippet = workspaceContext?.diffSummary().orEmpty()
                if (snippet.isNotBlank()) {
                    insert(snippet)
                }
            },
            fileBrowser = fileBrowser,
            fileViewer = fileViewer,
            onOpenFileBrowser = onOpenFileBrowser,
            onToggleDir = onToggleDir,
            onRetryDir = onRetryDir,
            onReloadFileBrowser = onReloadFileBrowser,
            onCollapseLastDir = onCollapseLastDir,
            onOpenFile = onOpenWorkspaceFile,
            onDownloadFile = onDownloadWorkspaceFile,
            fileDownloads = fileDownloads,
            onCancelFileDownload = onCancelWorkspaceDownload,
            onOpenDownloadedFile = onOpenDownloadedFile,
            onMediaSavedToPublic = onMediaSavedToPublic,
            onDismissFileDownloadError = onDismissFileDownloadError,
            onLoadMoreFile = onLoadMoreFile,
            onCloseFileViewer = onCloseFileViewer,
            onDismiss = dismiss,
        )
    } else if (fileViewer.visible) {
        // Also host the file viewer when opened directly from a `file://` link in chat prose,
        // without requiring the user to open the workspace sheet first.
        WorkspaceFileViewerDialog(
            state = fileViewer,
            onClose = onCloseFileViewer,
            onLoadMore = onLoadMoreFile,
            onRetry = { onOpenWorkspaceFile(fileViewer.relPath) },
            onDownloadFull = onDownloadWorkspaceFile,
            downloadState = fileDownloads[fileViewer.relPath] ?: FileDownloadUi(),
            onCancelFileDownload = { onCancelWorkspaceDownload(fileViewer.relPath) },
            onOpenDownloaded = onOpenDownloadedFile,
            onMediaSaved = onMediaSavedToPublic,
            onDismissDownloadError = { onDismissFileDownloadError(fileViewer.relPath) },
        )
    }
}
