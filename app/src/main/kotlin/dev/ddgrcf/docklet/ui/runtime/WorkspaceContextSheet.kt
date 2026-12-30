package dev.ddgrcf.docklet.ui.runtime

import dev.ddgrcf.docklet.ui.DiffCodeBlock
import dev.ddgrcf.docklet.ui.DiffLine
import dev.ddgrcf.docklet.ui.DiffStatText
import dev.ddgrcf.docklet.ui.DockletHaptics
import dev.ddgrcf.docklet.ui.DockletSheet
import dev.ddgrcf.docklet.ui.FullscreenDiffDialog
import dev.ddgrcf.docklet.ui.HairlineDivider
import dev.ddgrcf.docklet.ui.OpenFolderIcon
import dev.ddgrcf.docklet.ui.ProjectIcons
import dev.ddgrcf.docklet.ui.RefreshIconButton
import dev.ddgrcf.docklet.ui.SheetPageTab
import dev.ddgrcf.docklet.ui.SheetPages
import dev.ddgrcf.docklet.ui.WorkspaceFileBrowser
import dev.ddgrcf.docklet.ui.WorkspaceFileViewerDialog
import dev.ddgrcf.docklet.ui.formatDiffStats
import dev.ddgrcf.docklet.ui.parseSinglePatchSnippet
import dev.ddgrcf.docklet.ui.parseUnifiedDiffByFile
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.quantity
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.vm.FileDownloadUi
import dev.ddgrcf.docklet.vm.WorkspaceContextUi
import dev.ddgrcf.docklet.vm.WorkspaceFileBrowserUi
import dev.ddgrcf.docklet.vm.WorkspaceFileViewerUi

@Composable
private fun WorkspaceDiffContent(
    workspaceContext: WorkspaceContextUi,
    loading: Boolean,
    onAttachSummary: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val parsedByFile by androidx.compose.runtime.produceState(
        initialValue = if (workspaceContext.gitDiff.length < 8192) {
            parseUnifiedDiffByFile(workspaceContext.gitDiff)
        } else {
            emptyMap()
        },
        workspaceContext.gitDiff,
    ) {
        if (workspaceContext.gitDiff.length >= 8192) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                parseUnifiedDiffByFile(workspaceContext.gitDiff)
            }
        } else {
            value = parseUnifiedDiffByFile(workspaceContext.gitDiff)
        }
    }
    var expandedFile by rememberSaveable(workspaceContext.cwd, workspaceContext.changedFiles.size) {
        mutableStateOf(
            if (workspaceContext.changedFiles.size == 1) workspaceContext.changedFiles.first().path else null,
        )
    }
    var fullscreenPayload by remember { mutableStateOf<Triple<String, String, List<DiffLine>>?>(null) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (workspaceContext.changedFiles.isNotEmpty() || workspaceContext.gitDiff.isNotBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (workspaceContext.changedFiles.isNotEmpty()) {
                    WorkspaceActionButton(
                        icon = Icons.Rounded.Edit,
                        label = tr(R.string.docklet_insert_change_summary),
                        emphasized = true,
                        onClick = {
                            onAttachSummary()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (workspaceContext.gitDiff.isNotBlank()) {
                    WorkspaceActionButton(
                        icon = Icons.Rounded.OpenInFull,
                        label = tr(R.string.docklet_view_all_full_screen),
                        emphasized = workspaceContext.changedFiles.isEmpty(),
                        onClick = {
                            val allLines = parseSinglePatchSnippet(workspaceContext.gitDiff)
                            fullscreenPayload = Triple(
                                tr(R.string.docklet_all_changes, workspaceContext.gitBranch.ifBlank { "HEAD" }),
                                quantity(R.plurals.docklet_files, workspaceContext.changedFiles.size),
                                allLines,
                            )
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            HairlineDivider()
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .testTag("workspace_diff_sheet"),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (workspaceContext.changedFiles.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = when {
                            loading -> tr(R.string.docklet_reading_workspace)
                            workspaceContext.cwd.isBlank() -> tr(R.string.docklet_unable_to_get_working_directory_refresh)
                            workspaceContext.gitBranch.isBlank() -> tr(R.string.docklet_no_git_branch_found_in_the)
                            else -> tr(R.string.docklet_the_workspace_is_clean_no_uncommitted)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                workspaceContext.changedFiles.forEachIndexed { idx, f ->
                    val fileDiff = parsedByFile[f.path]
                    val isExpanded = expandedFile == f.path
                    item(key = "file-${f.path}") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable {
                                        expandedFile = if (isExpanded) null else f.path
                                    }
                                    .testTag("diff_file_row_${f.path}"),
                                color = if (isExpanded) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    Color.Transparent
                                },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = f.status,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = primaryColor,
                                    )
                                    Text(
                                        text = f.path,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    DiffStatText(added = f.added, removed = f.removed)
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = if (isExpanded) tr(R.string.docklet_collapse_file_diff) else tr(R.string.docklet_expand_file_diff),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            if (idx < workspaceContext.changedFiles.lastIndex && !isExpanded) {
                                HairlineDivider()
                            }
                        }
                    }
                    if (isExpanded) {
                        item(key = "diff-${f.path}") {
                            if (fileDiff != null && fileDiff.lines.isNotEmpty()) {
                                DiffCodeBlock(
                                    lines = fileDiff.lines,
                                    maxLines = 80,
                                    onCopyDiff = {
                                        clipboard.setText(AnnotatedString(fileDiff.lines.joinToString("\n") { it.text }))
                                    },
                                    onOpenFullscreen = {
                                        fullscreenPayload = Triple(
                                            f.path,
                                            formatDiffStats(fileDiff.added, fileDiff.removed),
                                            fileDiff.lines,
                                        )
                                    },
                                )
                            } else {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                ) {
                                    Text(
                                        text = when {
                                            loading -> tr(R.string.docklet_loading_file_diff_preview)
                                            f.status == "D" -> tr(R.string.docklet_this_file_was_deleted)
                                            else -> tr(R.string.docklet_no_text_diff_available_for_preview)
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fullscreenPayload?.let { (title, subtitle, lines) ->
        FullscreenDiffDialog(
            title = title,
            subtitle = subtitle,
            lines = lines,
            onCopyDiff = {
                clipboard.setText(AnnotatedString(lines.joinToString("\n") { it.text }))
            },
            onDismiss = { fullscreenPayload = null },
        )
    }
}

@Composable
fun WorkspaceContextSheet(
    workspaceContext: WorkspaceContextUi,
    loading: Boolean,
    initialTab: String = "diff",
    onRefresh: (includeDiff: Boolean) -> Unit,
    onAttachDiffSummary: () -> Unit,
    fileBrowser: WorkspaceFileBrowserUi = WorkspaceFileBrowserUi(),
    fileViewer: WorkspaceFileViewerUi = WorkspaceFileViewerUi(),
    onOpenFileBrowser: () -> Unit = {},
    onToggleDir: (String) -> Unit = {},
    onRetryDir: (String) -> Unit = {},
    onReloadFileBrowser: () -> Unit = {},
    onCollapseLastDir: () -> Boolean = { false },
    onOpenFile: (String) -> Unit = {},
    onDownloadFile: (String) -> Unit = {},
    fileDownloads: Map<String, FileDownloadUi> = emptyMap(),
    onCancelFileDownload: (String) -> Unit = {},
    onOpenDownloadedFile: (String) -> Unit = {},
    onDismissFileDownloadError: (String) -> Unit = {},
    onMediaSavedToPublic: (String, String, String) -> Unit = { _, _, _ -> },
    onLoadMoreFile: () -> Unit = {},
    onCloseFileViewer: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    var showFiles by rememberSaveable(initialTab) { mutableStateOf(initialTab == "files") }

    val changedCount = workspaceContext.changedFiles.size

    // Restores the directory this session last stayed in when the file tab becomes visible.
    LaunchedEffect(showFiles) {
        if (showFiles) onOpenFileBrowser()
    }

    DockletSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(580.dp)
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = buildString {
                            append(tr(R.string.docklet_workspace))
                            if (workspaceContext.gitBranch.isNotBlank()) {
                                append(" · ")
                                append(workspaceContext.gitBranch)
                            }
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val subtitle = workspaceContext.cwd
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.StartEllipsis,
                        )
                    }
                }
                RefreshIconButton(
                    refreshing = loading,
                    contentDescription = tr(R.string.docklet_refresh_workspace_context),
                    onClick = {
                        DockletHaptics.click(view)
                        if (showFiles) onReloadFileBrowser()
                        onRefresh(true)
                    },
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = tr(R.string.docklet_close_workspace))
                }
            }

            SheetPages(
                first = SheetPageTab(
                    label = if (changedCount > 0) tr(R.string.docklet_changes_diff, changedCount) else tr(R.string.docklet_changes_diff_2),
                    icon = ProjectIcons.Code,
                    modifier = Modifier.testTag("workspace_sheet_tab_diff"),
                ),
                second = SheetPageTab(
                    label = tr(R.string.docklet_file),
                    icon = OpenFolderIcon,
                    modifier = Modifier.testTag("workspace_sheet_tab_files"),
                ),
                showSecond = showFiles,
                onSelect = { files ->
                    DockletHaptics.tick(view)
                    showFiles = files
                    if (!files && workspaceContext.gitDiff.isBlank()) onRefresh(true)
                },
            ) { files ->
                if (files) {
                    WorkspaceFileBrowser(
                        state = fileBrowser,
                        changedFiles = workspaceContext.changedFiles,
                        onToggleDir = onToggleDir,
                        onOpenFile = onOpenFile,
                        onRetryDir = onRetryDir,
                        onReloadRoot = onReloadFileBrowser,
                        onCollapseLastDir = { showFiles && onCollapseLastDir() },
                        onBackAtRoot = onDismiss,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    WorkspaceDiffContent(
                        workspaceContext = workspaceContext,
                        loading = loading,
                        onAttachSummary = onAttachDiffSummary,
                        onDismiss = onDismiss,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }

    WorkspaceFileViewerDialog(
        state = fileViewer,
        onClose = onCloseFileViewer,
        onLoadMore = onLoadMoreFile,
        onRetry = { onOpenFile(fileViewer.relPath) },
        onDownloadFull = onDownloadFile,
        downloadState = fileDownloads[fileViewer.relPath] ?: FileDownloadUi(),
        onCancelFileDownload = { onCancelFileDownload(fileViewer.relPath) },
        onOpenDownloaded = onOpenDownloadedFile,
        onDismissDownloadError = { onDismissFileDownloadError(fileViewer.relPath) },
        onMediaSaved = onMediaSavedToPublic,
    )
}

@Composable
private fun WorkspaceActionButton(
    icon: ImageVector,
    label: String,
    emphasized: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val contentColor = if (emphasized) colors.primary else colors.onSurface
    val borderColor = if (emphasized) colors.primary.copy(alpha = 0.4f) else colors.outlineVariant
    Surface(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 44.dp),
        shape = RoundedCornerShape(10.dp),
        color = Color.Transparent,
        contentColor = contentColor,
        border = BorderStroke(0.5.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (emphasized) colors.primary else colors.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = contentColor,
                textAlign = TextAlign.Center,
            )
        }
    }
}
