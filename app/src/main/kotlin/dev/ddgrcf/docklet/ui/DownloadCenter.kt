package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.quantity
import dev.ddgrcf.docklet.i18n.tr
import androidx.compose.animation.animateColorAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Tune
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.data.UiPart
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras

@Composable
internal fun DownloadAction(media: UiPart.Media) {
    val session = LocalDownloads.current ?: return
    if (media.mediaId.isBlank()) return
    val req = remember(media, session) { session.request(media) }
    val key = remember(req) { req.key }
    val store = session.store
    val rows = store.rows.collectAsStateWithLifecycle()
    val row by remember(key, store) { derivedStateOf { rows.value.find { it.key == key } } }
    val item = row
    var show by remember(key) { mutableStateOf(false) }
    val saved = item?.record?.uri?.isNotEmpty() == true
    val active = item?.progress?.active == true
    IconButton(onClick = {
        if (item == null) store.start(req) else show = true
    }) {
        when {
            active -> {
                val p = item.progress
                val progressModifier = Modifier.size(24.dp).semantics { contentDescription = tr(R.string.docklet_view_download_progress) }
                if (p.total > 0) CircularProgressIndicator(
                    progress = { p.percent / 100f }, modifier = progressModifier, strokeWidth = 2.dp,
                ) else CircularProgressIndicator(progressModifier, strokeWidth = 2.dp)
            }
            saved -> Icon(Icons.Rounded.Check, tr(R.string.docklet_saved_view_file), tint = MaterialTheme.colorScheme.primary)
            item != null -> Icon(ActionIcons.Refresh, tr(R.string.docklet_view_unfinished_downloads))
            else -> Icon(Icons.Rounded.Download, tr(R.string.docklet_download_to_phone), tint = MaterialTheme.colorScheme.primary)
        }
    }
    if (show && item != null) DownloadSheet(store, item) { show = false }
}

data class DownloadNotice(
    val row: DownloadRow,
    val message: String? = null,
    val session: String = row.request.session,
    val alreadyDownloading: Boolean = false,
) {
    val text: String get() {
        message?.let { return it }
        if (alreadyDownloading) return tr(R.string.docklet_already_downloading)
        val name = safeDisplayName(row.request.name)
        if (row.progress.active) return tr(R.string.docklet_downloading_file, name)
        val error = row.progress.error ?: return tr(R.string.docklet_saved_2, name)
        return "${name.take(48)} · ${humanizeTransferError(error).take(72)}"
    }
    val action: String? get() = when {
        message != null -> null
        row.progress.error == null -> tr(R.string.docklet_view)
        row.record.outsideWorkspace -> tr(R.string.docklet_please_resend)
        else -> tr(R.string.docklet_retry)
    }
}

private class DownloadSnackbar(notice: DownloadNotice) : SnackbarVisuals {
    override val message = notice.text
    override val actionLabel = notice.action
    override val duration = if (notice.row.progress.error != null) SnackbarDuration.Long else SnackbarDuration.Short
    override val withDismissAction = false
    val icon = when {
        notice.message != null || notice.row.progress.error != null -> null
        notice.row.progress.active -> Icons.Rounded.Download
        else -> Icons.Rounded.Check
    }
}

internal data class DockletNoticePalette(
    val container: Color,
    val content: Color,
    val secondaryContent: Color,
    val action: Color,
    val warningAccent: Color,
    val errorAccent: Color,
    val border: Color,
    val divider: Color,
)

@Composable
internal fun dockletNoticePalette(): DockletNoticePalette {
    val colors = MaterialTheme.colorScheme
    val extras = DockletThemeExtras.colors
    return if (extras.isDark) {
        DockletNoticePalette(
            container = Color(0xFF2E3037),
            content = colors.onSurface,
            secondaryContent = colors.onSurface.copy(alpha = 0.62f),
            action = colors.primary,
            warningAccent = extras.warning,
            errorAccent = colors.error,
            border = Color.White.copy(alpha = 0.10f),
            divider = Color.White.copy(alpha = 0.12f),
        )
    } else {
        DockletNoticePalette(
            container = colors.inverseSurface,
            content = colors.inverseOnSurface,
            secondaryContent = colors.inverseOnSurface.copy(alpha = 0.62f),
            action = colors.inversePrimary,
            warningAccent = Color(0xFFF3BE78),
            errorAccent = Color(0xFFFFA59C),
            border = Color.White.copy(alpha = 0.06f),
            divider = colors.inverseOnSurface.copy(alpha = 0.14f),
        )
    }
}

@Composable
internal fun SessionSnackbarHost(host: SnackbarHostState, modifier: Modifier = Modifier) {
    val notice = dockletNoticePalette()
    val snackbarShape = RoundedCornerShape(12.dp)
    SnackbarHost(host, modifier) { data ->
        val visuals = data.visuals as? DownloadSnackbar
        val icon = visuals?.icon
        val action = visuals?.actionLabel
        val surfaceModifier = Modifier
            .padding(12.dp)
            .border(0.5.dp, notice.border, snackbarShape)
        if (icon == null || action == null) {
            Snackbar(
                snackbarData = data,
                modifier = surfaceModifier,
                shape = snackbarShape,
                containerColor = notice.container,
                contentColor = notice.content,
                actionColor = notice.action,
                actionContentColor = notice.action,
                dismissActionContentColor = notice.secondaryContent,
            )
        } else {
            Snackbar(
                modifier = surfaceModifier,
                shape = snackbarShape,
                containerColor = notice.container,
                contentColor = notice.content,
                actionContentColor = notice.action,
                action = {
                    TextButton(onClick = data::performAction) {
                        Text(action, color = notice.action)
                    }
                },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(data.visuals.message, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                }
            }
        }
    }
}

@Composable
internal fun DownloadNotifications(
    events: Flow<DownloadNotice>,
    host: SnackbarHostState,
    onViewDownload: (String) -> Unit,
    onRequestResend: (String) -> Unit,
) {
    val store = LocalDownloads.current?.store
    val requestResend by rememberUpdatedState(onRequestResend)
    val viewDownload by rememberUpdatedState(onViewDownload)
    LaunchedEffect(events, host, store) {
        events.collectLatest { notice ->
            val item = notice.row
            val result = host.showSnackbar(DownloadSnackbar(notice))
            if (result != SnackbarResult.ActionPerformed) return@collectLatest
            // 每次进度回调都会替换行对象，定位时按下载键查找最新的行。
            if (item.progress.error == null) {
                if (store?.rows?.value?.none { it.key == item.key } != true) viewDownload(item.key)
                return@collectLatest
            }
            if (store?.rows?.value?.none { it === item } == true) return@collectLatest
            if (item.record.outsideWorkspace) requestResend(tr(R.string.docklet_place_in_the_current_workspace_and, item.request.name))
            else store?.start(item.request)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DownloadSheet(store: Downloads, item: DownloadRow, dismiss: () -> Unit) {
    val req = item.request
    val saved = item.record.uri.isNotEmpty()
    ModalBottomSheet(
        onDismissRequest = dismiss,
        dragHandle = { SheetHandle() },
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        SessionNoticeLayer {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.primary,
                    ) {
                        Icon(if (saved) Icons.Rounded.Check else Icons.Rounded.Download, null, Modifier.padding(10.dp))
                    }
                    Text(req.name, style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                }
                DownloadControls(store, item, expanded = true)
            }
        }
    }
}

@Composable
private fun DownloadControls(store: Downloads, item: DownloadRow, expanded: Boolean = false) {
    val context = LocalContext.current
    val view = LocalView.current
    val notifyUser = rememberSessionNotice()
    val p = item.progress
    val req = item.request
    val mime = inferMediaMime(req.name, req.mime)
    val contract = remember(mime) { androidx.activity.result.contract.ActivityResultContracts.CreateDocument(mime) }
    val saveCopy = androidx.activity.compose.rememberLauncherForActivityResult(
        contract,
    ) { destination -> if (destination != null) store.saveCopy(item, destination, notifyUser) }
    val scope = rememberCoroutineScope()
    var preview by remember(item.key) { mutableStateOf<AttachmentSource?>(null) }
    preview?.let { source -> AttachmentPreview(source) { preview = null } }
    fun launch(share: Boolean) {
        scope.launch resolve@{
            val local = store.localUri(item.record)
            if (store.rows.value.none { it.record == item.record }) return@resolve
            if (local == null) {
                notifyUser(tr(R.string.docklet_file_expired_download_it_again))
                return@resolve
            }
            val source = AttachmentSource(local, req.name, mime)
            when {
                share -> source.share(context)?.let(notifyUser)
                source.kind == PreviewKind.EXTERNAL -> source.external(context)?.let(notifyUser)
                else -> preview = source
            }
        }
    }
    val apk = isApkMedia(mime, req.name)
    val saveAs = { saveCopy.launch(safeDisplayName(req.name)) }
    Column(Modifier.fillMaxWidth()) {
        if (!expanded) {
            DownloadRowHeader(
                item, apk, onOpen = { launch(false) }, onShare = { launch(true) }, onSaveAs = saveAs,
                onStart = { store.start(req) }, onPause = { store.pause(item) }, onRemove = { store.remove(item) },
            )
        }
        Text(
            if (item.phase == DownloadPhase.DOWNLOADING) transferProgressLabel(p.bytes, p.total, p.bytesPerSec) else item.status,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = if (p.error == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        )
        if (p.active) TransferProgressBar(p.bytes, p.total, modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
        else if (!expanded) Spacer(Modifier.height(8.dp))
        if (!expanded) return@Column
        if (item.record.uri.isNotEmpty()) {
            val buttonShape = RoundedCornerShape(12.dp)
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    DockletHaptics.click(view)
                    launch(false)
                },
                shape = buttonShape,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 46.dp),
            ) {
                Text(if (apk) tr(R.string.docklet_install) else tr(R.string.docklet_open_file))
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        DockletHaptics.tick(view)
                        launch(true)
                    },
                    shape = buttonShape,
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 44.dp),
                ) { Text(tr(R.string.docklet_share)) }
                OutlinedButton(
                    onClick = {
                        DockletHaptics.tick(view)
                        saveAs()
                    },
                    shape = buttonShape,
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 44.dp),
                ) { Text(tr(R.string.docklet_save_as)) }
            }
            if (apk) {
                TextButton({
                    DockletHaptics.tick(view)
                    store.start(req)
                }, Modifier.fillMaxWidth()) { Text(tr(R.string.docklet_download_again)) }
            }
            return@Column
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            when {
                p.active -> {
                    if (item.phase != DownloadPhase.SAVING) {
                        TextButton({ store.pause(item) }) { Text(tr(R.string.docklet_pause)) }
                        TextButton({ store.remove(item) }) { Text(tr(R.string.docklet_cancel)) }
                    }
                }
                item.progress.localPath.isNotEmpty() -> {
                    TextButton({ launch(false) }) { Text(if (apk) tr(R.string.docklet_install) else tr(R.string.docklet_open)) }
                    TextButton(saveAs) { Text(tr(R.string.docklet_choose_save_location)) }
                }
                else -> {
                    if (!item.record.outsideWorkspace) {
                        TextButton({ store.start(req) }) { Text(if (p.error == null) tr(R.string.docklet_resume) else tr(R.string.docklet_retry)) }
                    }
                    TextButton({ store.remove(item) }) { Text(tr(R.string.docklet_remove)) }
                }
            }
        }
    }
}

@Composable
private fun DownloadMenu(
    description: String,
    actions: List<Pair<String, () -> Unit>>,
    icon: ImageVector = Icons.Rounded.MoreHoriz,
) {
    var expanded by remember(actions.map { it.first }) { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, enabled = actions.isNotEmpty()) {
            Icon(icon, description, Modifier.size(20.dp))
        }
        DropdownMenu(expanded = expanded && actions.isNotEmpty(), onDismissRequest = { expanded = false }) {
            actions.forEach { (label, run) ->
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    expanded = false
                    run()
                })
            }
        }
    }
}

@Composable
internal fun DownloadRowHeader(
    item: DownloadRow,
    apk: Boolean,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onSaveAs: () -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onRemove: () -> Unit,
) {
    val p = item.progress
    val saved = item.record.uri.isNotEmpty()
    val local = saved || p.localPath.isNotEmpty()
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(item.request.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
            maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        // 改变状态时收起旧菜单，避免原先的「取消」被换成另一个操作。
        key(p.active, local, saved, item.record.outsideWorkspace) {
            when {
                item.phase == DownloadPhase.SAVING -> Unit
                p.active -> {
                    TextButton(onPause) { Text(tr(R.string.docklet_pause)) }
                    DownloadMenu(tr(R.string.docklet_more_file_actions), listOf(tr(R.string.docklet_cancel) to onRemove))
                }
                local -> {
                    TextButton(onOpen) { Text(tr(if (apk) R.string.docklet_install else R.string.docklet_open)) }
                    DownloadMenu(tr(R.string.docklet_more_file_actions), buildList {
                        if (saved) add(tr(R.string.docklet_share) to onShare)
                        add(tr(if (saved) R.string.docklet_save_as else R.string.docklet_choose_save_location) to onSaveAs)
                        if (item.request.path.isNotBlank() || (apk && saved)) add(tr(R.string.docklet_download_again) to onStart)
                    })
                }
                item.record.outsideWorkspace -> TextButton(onRemove) { Text(tr(R.string.docklet_remove)) }
                else -> {
                    TextButton(onStart) { Text(tr(if (p.error == null) R.string.docklet_resume else R.string.docklet_retry)) }
                    DownloadMenu(tr(R.string.docklet_more_file_actions), listOf(tr(R.string.docklet_remove) to onRemove))
                }
            }
        }
    }
}

private enum class DownloadFilter(val label: Int) {
    ALL(R.string.docklet_all),
    SESSION(R.string.docklet_downloads_this_session_only),
    DOWNLOADING(R.string.docklet_downloading),
    PENDING(R.string.docklet_pending),
    COMPLETED(R.string.docklet_completed),
}

@Composable
internal fun ColumnScope.DownloadList(initialDownloadKey: String?, onDownloadLocated: () -> Unit) {
    val session = LocalDownloads.current ?: return
    val store = session.store
    val rows by store.rows.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(DownloadFilter.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    val filters = rememberLazyListState()
    // 从通知定位时，当前筛选条件可能刚好排除了这项已完成的任务。
    LaunchedEffect(initialDownloadKey) {
        if (initialDownloadKey != null) {
            filter = DownloadFilter.ALL
            query = ""
            filters.requestScrollToItem(0)
        }
    }
    val visible = rows.filter {
        it.request.name.contains(query.trim(), true) && when (filter) {
            DownloadFilter.SESSION -> it.request.session == session.session && it.request.bridge == session.bridge
            DownloadFilter.DOWNLOADING -> it.progress.active
            DownloadFilter.COMPLETED -> it.record.uri.isNotEmpty()
            DownloadFilter.PENDING -> !it.progress.active && it.record.uri.isEmpty()
            DownloadFilter.ALL -> true
        }
    }
    DockletSearchField(
        value = query,
        onValueChange = { query = it },
        placeholder = tr(R.string.docklet_search_filenames),
        modifier = Modifier.fillMaxWidth(),
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), state = filters, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(DownloadFilter.entries) {
                FilterChip(filter == it, { filter = it }, { Text(tr(it.label)) })
            }
        }
        DownloadBatchMenu(visible, store::pause, store::start, store::clearCompleted)
    }
    if (visible.isEmpty()) Text(
        tr(if (rows.isEmpty()) R.string.docklet_no_download_history else R.string.docklet_no_matching_downloads),
        Modifier.align(Alignment.CenterHorizontally).padding(vertical = 32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val target = initialDownloadKey.takeIf { filter == DownloadFilter.ALL && query.isEmpty() }
    DownloadRows(visible, target, onDownloadLocated) { item ->
        DownloadControls(store, item)
    }
}

@Composable
internal fun DownloadBatchMenu(
    visible: List<DownloadRow>,
    onPause: (DownloadRow) -> Unit,
    onResume: (DownloadRequest) -> Unit,
    onClear: (Set<String>) -> Unit,
) {
    val pausable = visible.filter { it.progress.active && it.phase != DownloadPhase.SAVING }
    val resumable = visible.filter {
        !it.record.outsideWorkspace && !it.progress.active && it.record.uri.isEmpty() && it.progress.localPath.isBlank()
    }
    val completed = visible.filter { it.record.uri.isNotEmpty() }
    DownloadMenu(tr(R.string.docklet_download_batch_actions), buildList {
        if (pausable.size > 1) add(quantity(R.plurals.docklet_pause_items, pausable.size) to {
            pausable.forEach(onPause)
        })
        if (resumable.size > 1) add(quantity(R.plurals.docklet_resume_items, resumable.size) to {
            resumable.forEach { onResume(it.request) }
        })
        if (completed.isNotEmpty()) add(quantity(R.plurals.docklet_clear_completed_records, completed.size) to {
            onClear(completed.mapTo(mutableSetOf()) { it.key })
        })
    }, icon = Icons.Rounded.Tune)
}

@Composable
internal fun ColumnScope.DownloadRows(
    rows: List<DownloadRow>,
    initialDownloadKey: String?,
    onDownloadLocated: () -> Unit = {},
    content: @Composable ColumnScope.(DownloadRow) -> Unit,
) {
    val listState = rememberLazyListState()
    var highlight by remember { mutableStateOf<String?>(null) }
    val targetIndex = if (initialDownloadKey == null) -1 else rows.indexOfFirst { it.key == initialDownloadKey }
    LaunchedEffect(initialDownloadKey, targetIndex) {
        if (targetIndex >= 0) {
            listState.scrollToItem(targetIndex)
            highlight = initialDownloadKey
            onDownloadLocated()
        }
    }
    LaunchedEffect(highlight, initialDownloadKey) {
        if (highlight != null) {
            kotlinx.coroutines.delay(2_000)
            highlight = null
        }
    }
    LazyColumn(Modifier.weight(1f, false), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(rows, key = { it.key }) { item ->
            val colors = MaterialTheme.colorScheme
            val background by animateColorAsState(
                if (item.key == highlight) colors.primaryContainer else colors.surface,
                label = "download_row",
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = background,
                border = BorderStroke(0.5.dp, DockletThemeExtras.colors.hairline),
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) { content(item) }
            }
        }
    }
}
