package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.data.hostLeaf
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.proto.v1.*
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import dev.ddgrcf.docklet.vm.formatUserFacingError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal class DesktopActions(
    val request: suspend (String, String) -> DesktopSessionsResponse,
    val page: suspend (HistoryEntry, Long, Message?) -> GetMessagesResponse,
    val open: (Session) -> Unit,
)

internal fun String.isDesktopLink() = startsWith("desktop:")

@Composable
internal fun DesktopBadge(modifier: Modifier) {
    Icon(ProjectIcons.Desktop, tr(R.string.desktop_tab),
        modifier.background(MaterialTheme.colorScheme.surface, RoundedCornerShape(5.dp)).padding(2.dp).size(15.dp),
        tint = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun SessionPages(
    desktop: DesktopActions?,
    dismiss: () -> Unit,
    form: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
        if (desktop == null) {
            form()
            return@Column
        }
        val station = LocalAvatarBridgeId.current
        var browse by remember(station) { mutableStateOf(false) }
        var desktopVisited by remember(station) { mutableStateOf(false) }
        val position = animateFloatAsState(if (browse) 1f else 0f, tween(DockletMotion.Page), label = "sessionPage")
        val focus = LocalFocusManager.current
        fun select(next: Boolean) {
            if (next == browse) return
            focus.clearFocus()
            if (next) desktopVisited = true
            browse = next
        }
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(tr(R.string.desktop_add), style = MaterialTheme.typography.titleLarge)
            SheetTabs(Modifier.padding(top = 12.dp, bottom = 8.dp), position = position) {
                SheetTab(tr(R.string.docklet_new_session_2), selected = !browse, highlight = false) { select(false) }
                SheetTab(tr(R.string.desktop_tab), selected = browse, highlight = false) { select(true) }
            }
        }
        // 只有新建表单参与高度测量。桌面页加载、筛选和查看详情都不改变弹层锚点。
        Box(Modifier.fillMaxWidth().weight(1f, fill = false).clipToBounds().testTag("session_pages")) {
            Column(Modifier.fillMaxWidth().pageOffset(0, position), content = form)
            if (desktopVisited) {
                val desktopVisible by remember(position) { derivedStateOf { position.value > 0f } }
                Box(Modifier.matchParentSize().pageOffset(1, position)) {
                    DesktopBrowser(desktop, dismiss, visible = browse || desktopVisible)
                }
            }
        }
    }
}

private fun DesktopCandidate.label() = tr(when (mode) {
    "attach" -> R.string.desktop_attach
    "wait" -> R.string.desktop_wait
    "resume" -> R.string.desktop_resume
    else -> R.string.desktop_view
})

private fun HistoryEntry.caption() = title.ifBlank { cwd.hostLeaf().ifBlank { tool } }

internal fun List<DesktopCandidate>.matchingDesktop(query: String) = filter { item ->
    val entry = item.entry ?: return@filter false
    listOf(entry.tool, entry.cwd, entry.title).any { it.contains(query.trim(), ignoreCase = true) }
}

@Composable
private fun DesktopBrowser(actions: DesktopActions, dismiss: () -> Unit, visible: Boolean) {
    var refresh by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf(emptyList<DesktopCandidate>()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val list = remember { LazyListState() }
    // 首次进入桌面页或手动刷新时扫描。候选和搜索只保留到本次弹层关闭。
    LaunchedEffect(refresh) {
        loading = true
        error = null
        try {
            rows = actions.request("scan", "").candidates
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = formatUserFacingError(e, tr(R.string.desktop_failed))
        } finally {
            loading = false
        }
    }
    // 退出动画结束后移除详情和轮询，保留列表位置。
    if (!visible) return
    var picked by remember { mutableStateOf<DesktopCandidate?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).padding(bottom = 18.dp)) {
        val current = picked
        if (current != null) {
            DesktopDetail(current, actions, back = { picked = null }, dismiss)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            DockletSearchField(query, {
                query = it
                list.requestScrollToItem(0)
            }, tr(R.string.desktop_search), Modifier.weight(1f))
            RefreshIconButton(
                refreshing = loading && rows.isNotEmpty(),
                enabled = !loading,
                contentDescription = tr(R.string.docklet_refresh),
                onClick = { refresh++ },
                iconModifier = Modifier.size(DockletIconTokens.TopBarAction),
            )
        }
        val colors = MaterialTheme.colorScheme
        if (loading && rows.isEmpty()) {
            DesktopPlaceholderState(scanning = true, message = tr(R.string.desktop_scanning))
            return@Column
        }
        val matches = rows.matchingDesktop(query)
        if (error != null) {
            Box(Modifier.padding(top = 12.dp)) {
                ErrorBanner(
                    message = error!!,
                    actionLabel = tr(R.string.docklet_retry),
                    onAction = { refresh++ },
                )
            }
            if (matches.isEmpty()) return@Column
        } else if (matches.isEmpty()) {
            val hint = if (rows.isEmpty()) R.string.desktop_empty else R.string.desktop_no_match
            DesktopPlaceholderState(scanning = false, message = tr(hint))
            return@Column
        } else {
            Text(
                tr(R.string.desktop_hint),
                Modifier.padding(vertical = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        LazyColumn(state = list, modifier = Modifier.testTag("desktop_candidates")) {
            items(matches, key = { it.token }) { candidate ->
                val entry = candidate.entry ?: return@items
                Row(Modifier.fillMaxWidth().clickable(enabled = !loading) { picked = candidate }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(ProjectIconSlot), contentAlignment = Alignment.Center) {
                        ToolIcon(entry.tool, size = 23.dp, contentDescription = null)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(entry.caption(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row {
                            val style = MaterialTheme.typography.bodySmall
                            Text(entry.tool, style = style, maxLines = 1, color = colors.onSurfaceVariant)
                            if (entry.cwd.isNotBlank()) {
                                Text(" · ", style = style, color = colors.onSurfaceVariant)
                                Text(entry.cwd, Modifier.weight(1f), style = style, maxLines = 1,
                                    overflow = TextOverflow.StartEllipsis, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                    Text(candidate.label(), style = MaterialTheme.typography.labelMedium, color = colors.primary)
                    Icon(Icons.Rounded.ChevronRight, null, Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun DesktopPlaceholderState(scanning: Boolean, message: String) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            modifier = Modifier.size(44.dp),
            shape = RoundedCornerShape(12.dp),
            color = colors.surfaceContainerLow,
            border = BorderStroke(0.75.dp, DockletThemeExtras.colors.hairline),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (scanning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = colors.primary,
                    )
                } else {
                    Icon(
                        imageVector = ProjectIcons.Desktop,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ColumnScope.DesktopDetail(initial: DesktopCandidate, actions: DesktopActions, back: () -> Unit, dismiss: () -> Unit) {
    var candidate by remember { mutableStateOf(initial) }
    val entry = candidate.entry ?: return
    var reading by remember { mutableStateOf(false) }
    var waiting by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val owner = LocalLifecycleOwner.current
    // 等待只轮询一个进程。失去前台暂停，离开详情取消，恢复需单独确认。
    LaunchedEffect(waiting, owner) {
        if (!waiting) return@LaunchedEffect
        try {
            withTimeoutOrNull(300_000L) {
                owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    while (waiting) {
                        val update = actions.request("status", initial.token).candidates.single()
                        if (update.mode != "wait") {
                            candidate = update
                            waiting = false
                            break
                        }
                        delay(3000L)
                    }
                }
            }
            if (waiting) issue = tr(R.string.desktop_timeout)
            waiting = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            issue = formatUserFacingError(e, tr(R.string.desktop_failed))
            waiting = false
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { if (reading) reading = false else back() }, enabled = !submitting,
            modifier = Modifier.testTag("desktop_detail_back")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr(R.string.docklet_back))
        }
        ToolIcon(entry.tool, 26.dp)
        Text(entry.caption(), Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (reading) {
        DesktopTranscript(entry, actions)
        return
    }
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(entry.tool + " · " + entry.cwd, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (entry.preview.isNotBlank()) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Text(historyPreview(entry.preview), Modifier.fillMaxWidth().padding(14.dp),
                    style = MaterialTheme.typography.bodyMedium, maxLines = 5, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!entry.conversation?.id.isNullOrBlank()) {
            TextButton({ reading = true }, enabled = !submitting) { Text(tr(R.string.desktop_read)) }
        }
        Text(tr(when {
            waiting -> R.string.desktop_waiting
            candidate.mode == "attach" -> R.string.desktop_attach_hint
            candidate.mode == "wait" -> R.string.desktop_wait_hint
            candidate.mode == "resume" -> R.string.desktop_resume_hint
            else -> R.string.desktop_view_hint
        }), style = MaterialTheme.typography.bodyMedium)
        issue?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(4.dp))
    }
    if (candidate.mode in listOf("attach", "resume", "wait")) {
        Button(onClick = {
            issue = null
            if (candidate.mode == "wait") {
                waiting = !waiting
            } else if (!submitting) {
                submitting = true
                scope.launch {
                    try {
                        val result = actions.request("claim", candidate.token)
                        val session = result.session
                        if (session != null) {
                            dismiss()
                            actions.open(session)
                        } else {
                            candidate = result.candidates.single()
                            if (candidate.mode == "wait") issue = tr(R.string.desktop_busy)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        issue = formatUserFacingError(e, tr(R.string.desktop_failed))
                    } finally {
                        submitting = false
                    }
                }
            }
        }, enabled = !submitting, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
            if (submitting || waiting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
            Text(if (waiting) tr(R.string.desktop_cancel) else candidate.label(), Modifier.padding(horizontal = 8.dp))
        }
    }
}

@Composable
private fun DesktopTranscript(entry: HistoryEntry, actions: DesktopActions) {
    var rows by remember { mutableStateOf(emptyList<Message>()) }
    var more by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var issue by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(page) {
        loading = true
        issue = null
        try {
            val data = actions.page(entry, rows.firstOrNull()?.seq ?: 0L, rows.lastOrNull())
            val existing = if (data.reset_reason == ResetReason.RESET_REASON_NONE) rows else emptyList()
            rows = (data.messages + existing).distinctBy { it.seq }
            more = data.has_more && data.messages.isNotEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            issue = formatUserFacingError(e, tr(R.string.desktop_failed))
        } finally {
            loading = false
        }
    }
    LazyColumn(Modifier.fillMaxWidth(), reverseLayout = true) {
        items(rows.asReversed(), key = { it.seq }) { message ->
            if (message.role == Role.ROLE_USER || message.role == Role.ROLE_ASSISTANT) {
                val text = message.parts.mapNotNull { it.text?.text }.joinToString("\n")
                if (text.isNotBlank()) {
                    Text(if (message.role == Role.ROLE_USER) tr(R.string.desktop_user) else entry.tool,
                        Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(text, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        item {
            issue?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (loading) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            } else if (more || issue != null) TextButton({ page++ }) {
                Text(tr(if (issue != null) R.string.docklet_retry else R.string.desktop_older))
            } else if (rows.isEmpty()) Text(tr(R.string.desktop_no_text))
        }
    }
}
