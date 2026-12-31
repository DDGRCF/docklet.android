// 2026-12-23 拖放创建工程并以动态轮廓指示归属。
// 2026-12-22 历史返回定位、正文结果和文件夹式会话工程。
package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.data.projects.ConversationOrder
import dev.ddgrcf.docklet.data.projects.ConversationProject
import dev.ddgrcf.docklet.data.projects.InsertAt
import dev.ddgrcf.docklet.data.projects.MemberBindings
import dev.ddgrcf.docklet.data.projects.ProjectBlock
import dev.ddgrcf.docklet.data.projects.bindSessions
import dev.ddgrcf.docklet.data.projects.memberKey
import dev.ddgrcf.docklet.data.projects.orderKey
import dev.ddgrcf.docklet.data.projects.orderedBlocks
import dev.ddgrcf.docklet.data.projects.projectBlocks
import dev.ddgrcf.docklet.data.projects.projectTitle
import dev.ddgrcf.docklet.data.projects.putProject
import dev.ddgrcf.docklet.data.projects.sessionMemberKey
import dev.ddgrcf.docklet.data.projects.temporaryMemberKey
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.quantity
import dev.ddgrcf.docklet.i18n.tr
import androidx.compose.material3.TabRowDefaults
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.animation.animateColorAsState
import dev.ddgrcf.docklet.data.HistoryHit
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ddgrcf.docklet.core.store.HistoryEntity
import dev.ddgrcf.docklet.data.RestoreKey
import dev.ddgrcf.docklet.data.RestoreStatus
import dev.ddgrcf.docklet.core.store.SessionEntity
import dev.ddgrcf.docklet.data.SessionActivityState
import dev.ddgrcf.docklet.data.SessionLiveActivity
import dev.ddgrcf.docklet.data.toFallbackActivity
import dev.ddgrcf.docklet.motion.behavior.Visit
import dev.ddgrcf.docklet.proto.v1.ToolInfo
import dev.ddgrcf.docklet.proto.v1.Workspace
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import dev.ddgrcf.docklet.vm.BridgeViewModel
import dev.ddgrcf.docklet.vm.liveConversations
import dev.ddgrcf.docklet.vm.liveKey
import dev.ddgrcf.docklet.vm.QuotaInfoUi
import dev.ddgrcf.docklet.vm.WorkspacePickerUiState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.clickable

/** 按电脑展示会话、工程与本地可检索历史。 */
@Composable
fun BridgeScreen(
    bridgeId: String,
    vm: BridgeViewModel,
    onBack: () -> Unit,
    onOpenSession: (sid: String, tool: String, title: String, convId: String, structured: Boolean) -> Unit,
    onOpenHistory: (HistoryEntity) -> Unit,
) {
    val bridgeName by remember(vm, bridgeId) { vm.workstationName(bridgeId) }
        .collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(bridgeId) { vm.onScreenVisible(bridgeId) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, bridgeId) {
        var skipInitialResume = true
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (skipInitialResume) {
                    skipInitialResume = false
                } else {
                    vm.refreshSessionsQuietly(bridgeId)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val snapshot by vm.sessionSnapshot.collectAsStateWithLifecycle()
    val current = snapshot?.takeIf { it.bridgeId == bridgeId }
    val sessions = current?.rows.orEmpty()
    val history by vm.history.collectAsStateWithLifecycle()
    val tools by vm.tools.collectAsStateWithLifecycle()
    val workspaces by vm.workspaces.collectAsStateWithLifecycle()
    val toolQuotas by vm.toolQuotas.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val syncingHistory by vm.syncingHistory.collectAsStateWithLifecycle()
    val pullRefreshing by vm.pullRefreshing.collectAsStateWithLifecycle()
    val startingSession by vm.startingSession.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val hiddenHistoryCount by vm.hiddenHistoryCount.collectAsStateWithLifecycle()
    val sessionActivities by vm.sessionActivities.collectAsStateWithLifecycle()
    val online by remember(vm, bridgeId) { vm.bridgeOnline(bridgeId) }
        .collectAsStateWithLifecycle(initialValue = false)
    val restores by vm.restoreStatus.collectAsStateWithLifecycle()
    val handoverBusy by vm.handoverBusy.collectAsStateWithLifecycle()
    val workspacePicker by vm.workspacePicker.collectAsStateWithLifecycle()

    val agentIdentities = rememberAgentIdentities(bridgeId)
    val projectState = rememberConversationProjects(bridgeId)
    val readyStation by vm.readyStation.collectAsStateWithLifecycle()
    val station = readyStation?.takeIf { it.bridgeId == bridgeId }
    var groupsOpen by rememberSaveable(bridgeId) { mutableStateOf(false) }
    CompositionLocalProvider(
        LocalAgentIdentities provides agentIdentities,
        LocalAvatarBridgeId provides bridgeId,
    ) {
    if (online && !groupsOpen && station != null) {
        SyncGroupSessions(bridgeId, vm, projectState, agentIdentities)
    }
    if (groupsOpen && station != null) {
        WorkstationGroups(bridgeId, { vm.agentGroup(bridgeId, it) }, projects = projectState, attachments = { room ->
            rememberGroupAttachments(bridgeId, room) {
                WorkstationGroupAttachments(
                    sendItem = { item, receipt, progress -> vm.uploadGroupMedia(bridgeId, room, item, receipt, progress) },
                    fetchItem = { part, progress -> vm.fetchGroupMedia(bridgeId, part, progress) },
                )
            }
        }, searchFiles = { cwd, query ->
            vm.listGroupFiles(bridgeId, cwd, query)
        }, openSession = { session ->
            onOpenSession(session.session_id, session.tool, session.title.ifBlank { session.tool },
                session.conversation_id, vm.isStructured(session.tool))
        }) { groupsOpen = false }
    }
    BridgeContent(
        projectState = projectState,
        desktop = if (station?.desktopSessions == true) DesktopActions(
            request = { action, token -> vm.desktopSessions(bridgeId, action, token) },
            page = { entry, before, tail -> vm.desktopPage(bridgeId, entry, before, tail) },
            open = { session ->
                onOpenSession(session.id, session.tool, session.title.ifBlank { session.tool },
                    session.conversation?.id.orEmpty(), !session.id.isDesktopLink() && vm.isStructured(session.tool))
            },
        ) else null,
        stats = vm::workstationStats,
        onOpenGroups = if (station != null) ({ groupsOpen = true }) else null,
        bridgeName = bridgeName ?: tr(R.string.docklet_workstation),
        bridgeId = bridgeId,
        sessions = sessions,
        sessionsReady = current != null,
        previousSessions = current?.previous.orEmpty(),
        history = remember(bridgeId, history, current?.previous) {
            withPreviousHistory(bridgeId, history, current?.previous.orEmpty())
        },
        sessionActivities = sessionActivities,
        online = online,
        restoreStatus = { entry -> restores[RestoreKey(entry.bridgeId, entry.tool, entry.convId, entry.cwd)] },
        tools = tools,
        workspaces = workspaces,
        toolQuotas = toolQuotas,
        refreshPickerQuotas = vm::refreshPickerQuotas,
        loading = loading,
        syncingHistory = syncingHistory,
        pullRefreshing = pullRefreshing,
        startingSession = startingSession,
        error = error,
        hiddenHistoryCount = hiddenHistoryCount,
        onBack = onBack,
        onRefresh = { vm.refresh(userInitiated = true) },
        onClickSession = { s ->
            val resolvedTitle = s.displayName()
            if (s.live) {
                onOpenSession(s.sid, s.tool, resolvedTitle, s.convId ?: "", !s.sid.isDesktopLink() && vm.isStructured(s.tool))
            } else if (!s.convId.isNullOrBlank()) {
                vm.startOrResume(s.tool, s.cwd, s.convId.orEmpty()) { session, cid, structured ->
                    onOpenSession(session.id, s.tool, resolvedTitle, cid, structured)
                }
            }
        },
        onClickHistory = onOpenHistory,
        searchBody = vm::searchHistoryText,
        onStartNew = { tool, cwd, onStarted ->
            if (tool.equals("shell", ignoreCase = true)) {
                vm.startShellTerminal(cwd) { sid, title ->
                    onStarted(sid, null)
                    onOpenSession(sid, "shell", title, "", false)
                }
            } else {
                vm.startOrResume(tool, cwd) { session, convId, structured ->
                    val sid = session.id
                    val pending = AvatarSession(tool, "", sid).pending
                    agentIdentities.clear(pending)
                    AgentAvatarHub.forget(bridgeId, pending)
                    onStarted(sid, convId)
                    agentIdentities.trackStart(session)
                    onOpenSession(sid, tool, sid, convId, structured)
                }
            }
        },
        handoverBusy = handoverBusy,
        onHandoverSession = { sourceSid, targetTool, targetSid, note, includeCtx ->
            vm.handover(sourceSid, targetTool, targetSid, note, includeCtx) { sid, tool, title, convId, structured ->
                onOpenSession(sid, tool, title, convId, structured)
            }
        },
        onDeleteSession = vm::deleteSession,
        onDeleteHistory = vm::deleteHistory,
        onRestoreHiddenHistory = vm::restoreHiddenHistory,
        workspacePicker = workspacePicker,
        onOpenWorkspacePicker = { vm.openWorkspacePicker() },
        onCloseWorkspacePicker = vm::closeWorkspacePicker,
        onBrowseWorkspaceDir = { path -> vm.browseWorkspaceDir(path) },
        onToggleWorkspaceHidden = vm::toggleWorkspacePickerHidden,
        onCreateWorkspaceFolder = { folderName, registerAsWorkspace, onSelected ->
            vm.createWorkspaceFolder(folderName, registerAsWorkspace, onSelected)
        },
        onSelectCurrentWorkspace = { onSelected ->
            vm.selectCurrentDirAsWorkspace(onSelected)
        },
    )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BridgeContent(
    bridgeName: String,
    sessions: List<SessionEntity>,
    history: List<HistoryEntity>,
    tools: List<ToolInfo>,
    workspaces: List<Workspace>,
    error: String?,
    toolQuotas: Map<String, QuotaInfoUi> = emptyMap(),
    refreshPickerQuotas: suspend () -> Unit = {},
    sessionActivities: Map<String, SessionLiveActivity> = emptyMap(),
    online: Boolean = true,
    restoreStatus: (HistoryEntity) -> RestoreStatus? = { null },
    sessionsReady: Boolean = true,
    previousSessions: List<SessionEntity> = emptyList(),
    loading: Boolean = false,
    syncingHistory: Boolean = false,
    pullRefreshing: Boolean = false,
    startingSession: Boolean = false,
    isDemo: Boolean = false,
    hiddenHistoryCount: Int = 0,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onClickSession: (SessionEntity) -> Unit,
    onClickHistory: (HistoryEntity) -> Unit,
    searchBody: suspend (String, String) -> Map<String, HistoryHit> = { _, _ -> emptyMap() },
    onStartNew: (tool: String, cwd: String, onStarted: (String, String?) -> Unit) -> Unit,
    onDeleteSession: (SessionEntity) -> Unit = {},
    onDeleteHistory: (HistoryEntity) -> Unit = {},
    onRestoreHiddenHistory: () -> Unit = {},
    handoverBusy: Boolean = false,
    onHandoverSession: (
        sourceSid: String,
        targetTool: String,
        targetSid: String?,
        note: String,
        includeContext: Boolean,
    ) -> Unit = { _, _, _, _, _ -> },
    workspacePicker: WorkspacePickerUiState = WorkspacePickerUiState(),
    onOpenWorkspacePicker: () -> Unit = {},
    onCloseWorkspacePicker: () -> Unit = {},
    onBrowseWorkspaceDir: (String) -> Unit = {},
    onToggleWorkspaceHidden: () -> Unit = {},
    onCreateWorkspaceFolder: (folderName: String, registerAsWorkspace: Boolean, onSelected: (String) -> Unit) -> Unit = { _, _, _ -> },
    onSelectCurrentWorkspace: ((String) -> Unit) -> Unit = {},
    bridgeId: String = "",
    desktop: DesktopActions? = null,
    onOpenGroups: (() -> Unit)? = null,
    stats: StatsRequest? = null,
    projectState: ConversationProjectsState = rememberConversationProjects(bridgeId, isDemo),
) {
    var tabIdx by rememberSaveable { mutableIntStateOf(0) }
    var showStartSheet by rememberSaveable(bridgeId) { mutableStateOf(false) }
    var pickedWorkspaceCwd by remember { mutableStateOf<String?>(null) }
    var pickedWorkspaceSeq by remember { mutableIntStateOf(0) }
    var revealedKey by remember { mutableStateOf<String?>(null) }
    var pendingStopSession by remember { mutableStateOf<SessionEntity?>(null) }
    var sheetSession by remember(bridgeId) { mutableStateOf<SessionEntity?>(null) }
    var handoverSource by remember { mutableStateOf<SessionEntity?>(null) }
    var rename by remember(bridgeId) { mutableStateOf<RenameConversation?>(null) }
    var sheetHistory by remember(bridgeId) { mutableStateOf<HistoryEntity?>(null) }
    val avatars = if (!isDemo && bridgeId.isNotBlank() && LocalAvatarBridgeId.current == bridgeId)
        LocalAgentIdentities.current else null
    var editingAvatar by remember(bridgeId) { mutableStateOf<AvatarSession?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var refreshFromToolbar by remember { mutableStateOf(false) }
    val toolbarRefreshing = pullRefreshing && refreshFromToolbar && !searching
    var query by rememberSaveable { mutableStateOf("") }
    val prefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("conversation_view", 0)
    var boardView by remember(bridgeId) { mutableStateOf(!isDemo && prefs.getBoolean("board_view", false)) }
    var boardIdleExpanded by rememberSaveable(bridgeId) { mutableStateOf(false) }
    fun setBoardView(next: Boolean) {
        boardView = next
        if (!isDemo) prefs.edit().putBoolean("board_view", next).apply()
    }
    var storedPins by remember(bridgeId) { mutableStateOf(prefs.getStringSet("pinned", emptySet()).orEmpty().toSet()) }
    var archived by remember { mutableStateOf(prefs.getStringSet("archived", emptySet()).orEmpty().toSet()) }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    fun SessionEntity.pinKey() = "$bridgeId:${convId?.takeUnless { it.isBlank() || it.startsWith("_pending_") } ?: temporaryMemberKey()}"
    fun HistoryEntity.pinKey() = "$bridgeId:$convId"
    fun savePins(next: Set<String>) {
        storedPins = next
        if (!isDemo) prefs.edit().putStringSet("pinned", next).apply()
    }
    val namedHistory = remember(sessions, history) { historyWithLiveTitles(history, liveConversations(sessions)) }
    val sources = remember(namedHistory) { namedHistory.associateBy { it.historyKey() } }
    val namedSessions = remember(sessions, sources) {
        sessions.map { row ->
            val title = sources[row.liveKey()]?.title
            if (title == null || title == row.title) row else row.copy(title = title)
        }
    }
    val liveByKey = remember(namedSessions) { liveConversations(namedSessions) }
    val sessionGroups = remember(namedHistory, namedSessions, archived, sessionActivities, online) {
        sessionRelations(namedHistory.filterNot { it.pinKey() in archived }, namedSessions,
            if (online) sessionActivities else emptyMap(), archived)
    }
    fun runningChildren(group: HistoryGroup) = if (!online) 0 else group.running { child ->
        val live = liveByKey[child.historyKey()] ?: return@running false
        (sessionActivities[live.sid] ?: live.toFallbackActivity()).state == SessionActivityState.WORKING
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    var today by remember { mutableStateOf(LocalDate.now()) }
    val saved = projectState.snapshot
    // 已中断的实例只参与工程和顺序的标识迁移，会话列表始终只用当前实例。
    val bindingRows = remember(sessions, previousSessions) { sessions + previousSessions }
    val bindings = remember(bindingRows) { MemberBindings(bindingRows) }
    val pinned = remember(storedPins, bindingRows) {
        if (storedPins.isEmpty()) storedPins else storedPins.toMutableSet().apply {
            for (row in bindingRows) {
                if (remove("$bridgeId:${row.temporaryMemberKey()}")) add(row.pinKey())
            }
        }
    }
    fun togglePin(id: String) = savePins(if (id in pinned) pinned - id else pinned + id)
    val projects = remember(saved.projects, bindings) { saved.projects.bindSessions(bindings) }
    val owners = remember(projects) { projects.flatMap { p -> p.members.map { it to p } }.toMap() }
    val allBlocks = remember(namedSessions, projects) { projectBlocks(namedSessions, projects, owners) }
    val listReady = sessionsReady && (!loading || sessions.isNotEmpty())
    val order = remember(saved.order, bindings, allBlocks, listReady) {
        if (listReady) saved.order.bind(bindings).reconcile(allBlocks, owners) else saved.order
    }
    var projectDialog by remember(bridgeId) { mutableStateOf<ProjectDialog?>(null) }
    val boundDialog = when (val prompt = projectDialog) {
        is ProjectDialog.Move -> bindings.keys[prompt.key]?.let { prompt.copy(key = it) } ?: prompt
        is ProjectDialog.Create -> prompt.include?.let { bindings.keys[it] }?.let { prompt.copy(include = it) } ?: prompt
        else -> prompt
    }
    if (boundDialog !== projectDialog) SideEffect { projectDialog = boundDialog }
    var expanded by rememberSaveable(bridgeId) { mutableStateOf(emptySet<String>()) }
    var group by rememberSaveable(bridgeId) { mutableStateOf("") }
    fun saveLayout(next: List<ConversationProject>, sorted: ConversationOrder) {
        if (projectState.snapshot !== saved) return
        projectState.save(next, sorted, saved)
        if (next.none { it.id == group }) group = ""
        expanded = expanded.intersect(next.map { it.id })
    }
    fun saveProjects(next: List<ConversationProject>) = saveLayout(next, projectState.snapshot.order)
    LaunchedEffect(bridgeId, saved, order, projects, pinned) {
        if (pinned != storedPins) savePins(pinned)
        if ((projects != saved.projects || order != saved.order) && projectState.snapshot == saved) {
            saveLayout(projects, order)
        }
    }
    val blocks = remember(allBlocks, order, pinned) {
        orderedBlocks(allBlocks, order) { it.pinKey() in pinned }
    }
    var recent by rememberSaveable(bridgeId) { mutableStateOf(false) }
    var days by rememberSaveable(bridgeId) { mutableIntStateOf(0) }
    var project by rememberSaveable(bridgeId) { mutableStateOf("") }
    var tool by rememberSaveable(bridgeId) { mutableStateOf("") }
    val filtered = recent || days != 0 || project.isNotEmpty() || tool.isNotEmpty() || group.isNotEmpty()
    fun resetFilters() { recent = false; days = 0; project = ""; tool = ""; group = "" }
    val visits = remember(bridgeId, recent, tabIdx) {
        if (recent) recentVisits(context, bridgeId).withIndex().associate { it.value to it.index } else emptyMap()
    }
    val term = query.trim()
    val lookup = if (tabIdx == 1 && searching) term else ""
    var hits by remember(bridgeId, lookup) { mutableStateOf(emptyMap<String, HistoryHit>()) }
    var pending by remember(bridgeId, lookup) { mutableStateOf(lookup.isNotEmpty()) }
    var failed by remember(bridgeId, lookup) { mutableStateOf(false) }
    LaunchedEffect(bridgeId, lookup) {
        if (lookup.isEmpty()) return@LaunchedEffect
        kotlinx.coroutines.delay(260)
        try {
            hits = searchBody(bridgeId, lookup)
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (e: Exception) {
            failed = true
            android.util.Log.w("HistoryFinder", tr(R.string.docklet_failed_to_search_session_content, e.javaClass.simpleName))
        } finally {
            pending = false
        }
    }
    val visibleHistory = remember(namedHistory, archived, showArchived) {
        namedHistory.filter { (it.pinKey() in archived) == showArchived }
    }
    val matches = remember(term, blocks, visibleHistory, pinned, owners, days, today, project, tool, group, recent, visits, hits) {
        fun match(vararg values: String?) = term.isEmpty() || values.any { it?.contains(term, true) == true }
        val active = if (term.isEmpty()) namedSessions else blocks.flatMap { it.rows }.filter {
            match(it.sid, it.title, it.tool, it.cwd, it.lastReplyPreview, owners[it.memberKey()]?.name)
        }
        val since = historySince(today, days)
        val past = visibleHistory.filter {
            val owner = owners[it.memberKey()]
            (!recent || it.branchKey() in visits) && it.updatedMs >= since &&
                (project.isBlank() || it.cwd == project) && (tool.isBlank() || it.tool == tool) &&
                (group.isBlank() || group == owner?.id) && (it.convId in hits ||
                match(it.convId, it.title, it.tool, it.cwd, it.preview, owner?.name))
        }
        active.sortedByDescending { it.pinKey() in pinned } to
            if (recent) past.sortedBy { visits[it.branchKey()] } else past.sortedByDescending { it.pinKey() in pinned }
    }
    val groups = remember(matches.second, term, filtered) {
        historyGroups(matches.second, searching = term.isNotBlank() || filtered)
    }
    val blockByRow = remember(blocks) {
        buildMap {
            for (block in blocks) {
                if (block.folder != null) put(block.orderKey(), block)
                for (row in block.rows) put(row.sid, block)
            }
        }
    }
    var relatedKey by rememberSaveable(bridgeId) { mutableStateOf<String?>(null) }
    val relatedGroup = relatedKey?.let { key ->
        val candidates = if (tabIdx == 0) sessionGroups.values else groups
        candidates.find { it.main.branchKey() == key && it.count > 0 }
    }
    LaunchedEffect(relatedKey, relatedGroup == null) {
        if (relatedGroup == null) relatedKey = null
    }
    fun title(h: HistoryEntity) = conversationTitle(null, h)
    val sessionsListState = rememberLazyListState()
    val historyListState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    fun showNotice(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    val folding = remember(bridgeId) { androidx.compose.runtime.mutableStateMapOf<String, FolderMotion>() }
    fun toggleFolder(id: String) {
        val open = id !in expanded
        expanded = if (open) expanded + id else expanded - id
        val motion = folding.getOrPut(id) { FolderMotion(!open) }
        scope.launch {
            motion.move(open)
            if ((id in expanded) == open) folding.remove(id)
        }
    }
    val drag = remember(bridgeId) { ProjectDrag() }
    val frozen = drag.source != null || drag.holdLayout
    LaunchedEffect(projectState, frozen) {
        if (!frozen) projectState.collectUpdates { drag.source == null && !drag.holdLayout }
    }
    val holdRows = drag.holdLayout || (drag.source != null && drag.landing == null && term.isBlank())
    val sections = remember(blocks, expanded, term, matches.first, holdRows) {
        when {
            holdRows -> sessionSections(drag.previousBlocks, expanded + listOfNotNull(drag.group?.id))
            term.isNotBlank() -> listOf(SessionSection(ProjectBlock(null, matches.first), header = false, open = true))
            else -> sessionSections(blocks, expanded)
        }
    }
    val bySid = remember(sessions) { sessions.associateBy { it.sid } }
    fun display(s: SessionEntity) = s.displayName()
    val hasAttentionSessions = remember(namedSessions, sessionActivities) {
        namedSessions.any { s ->
            if (!s.live) return@any false
            val st = (sessionActivities[s.sid] ?: s.toFallbackActivity()).state
            st == SessionActivityState.APPROVAL || st == SessionActivityState.INPUT || st == SessionActivityState.ERROR
        }
    }
    val boardLanes = remember(matches.first, sessionActivities) {
        val attention = mutableListOf<SessionEntity>()
        val running = mutableListOf<SessionEntity>()
        val done = mutableListOf<SessionEntity>()
        val idle = mutableListOf<SessionEntity>()
        for (s in matches.first) {
            val act = sessionActivities[s.sid] ?: s.toFallbackActivity()
            when {
                s.live && (act.state == SessionActivityState.APPROVAL || act.state == SessionActivityState.INPUT || act.state == SessionActivityState.ERROR) -> attention += s
                s.live && act.state == SessionActivityState.WORKING -> running += s
                s.live && act.state == SessionActivityState.IDLE && act.unseenCompletion -> done += s
                else -> idle += s
            }
        }
        attention.sortBy { s ->
            when ((sessionActivities[s.sid] ?: s.toFallbackActivity()).state) {
                SessionActivityState.APPROVAL -> 0
                SessionActivityState.INPUT -> 1
                else -> 2
            }
        }
        BoardSessionLanes(attention, running, done, idle)
    }
    val newName = remember(drag.source, projects) {
        drag.source?.session?.let { projectTitle(display(it), projects, tr(R.string.docklet_new_project)) }.orEmpty()
    }
    val gesture = if (tabIdx != 0 || boardView) Modifier else projectGestures(drag, sessionsListState,
        resolve = resolve@{ source, key ->
            val member = source.session?.memberKey() ?: return@resolve null
            if (bySid[source.sid]?.memberKey() != member) return@resolve null
            if (key.isEmpty()) return@resolve owners[member]?.let { ProjectDrop("", it.id, null, it.name, remove = true) }
            val other = bySid[key]?.memberKey()
            if (other == member) return@resolve null
            val folder = if (other != null) owners[other] else projects.find { "folder:${it.id}" == key }
            when {
                folder != null && member !in folder.members -> ProjectDrop(key, folder.id, null, folder.name)
                folder == null && other != null && newName.isNotEmpty() -> ProjectDrop(key, null, other, newName)
                else -> null
            }
        },
        insert = insert@{ source, key, after, remove ->
            if (term.isNotBlank()) return@insert null
            val from = blockByRow[source.sid] ?: return@insert null
            val to = blockByRow[key] ?: return@insert null
            if (source.session != null && bySid[source.sid]?.memberKey() != source.key) return@insert null
            val destination = to.folder?.takeIf {
                source.session != null && it.id in expanded && key in bySid && (from !== to || !remove)
            }
            if (source.session != null && from.folder != null && !remove && destination == null) return@insert null
            val anchor = if (destination != null) bySid.getValue(key).memberKey() else to.orderKey()
            if (source.key == anchor || (source.block != null && from == to)) return@insert null
            val pinnedSource = source.session?.pinKey() in pinned
            val pinnedTarget = (destination != null || to.folder == null) && bySid[key]?.pinKey() in pinned
            if (pinnedSource != pinnedTarget) return@insert null
            val edge = when {
                destination != null || to.folder == null -> key
                remove && from == to && to.folder.automatic && to.folder.members.size <= 2 ->
                    to.rows.firstOrNull { it.sid != source.sid }?.sid ?: key
                !after || to.folder.id !in expanded -> to.orderKey()
                else -> to.rows.lastOrNull { it.sid != source.sid }?.sid ?: to.orderKey()
            }
            val entering = destination?.takeIf { from !== to }
            ProjectDrop(edge, entering?.id, null, entering?.name.orEmpty(),
                remove = remove && entering == null, insert = InsertAt(destination?.id.orEmpty(), anchor, after))
        },
        menu = { if (it.session != null) sheetSession = it.session else projectDialog = it.block?.folder?.let { folder -> ProjectDialog.Actions(folder.id) } },
        drop = { source, target ->
            val insertion = target.insert
            if (target.remove || insertion != null) {
                val moved = saved.copy(projects = projects, order = order).move(
                    source.key, blockByRow[source.sid], blocks, target.remove, insertion,
                )
                saveLayout(moved.projects, moved.order)
                source.sid
            } else {
                val folder = if (target.folder != null) projects.first { it.id == target.folder }
                    else ConversationProject(java.util.UUID.randomUUID().toString(), target.name,
                        setOfNotNull(target.other), automatic = true, anchor = target.other)
                val nextOrder = target.other?.let { order.replace(it, "folder:${folder.id}") } ?: order
                saveLayout(projects.putProject(folder.copy(members = folder.members + source.key)), nextOrder)
                if (searching) { searching = false; query = "" }
                drag.landedFolder = folder.id
                if (folder.id in expanded) source.sid else "folder:${folder.id}"
            }
        })

    val hasArchive = remember(history, archived) { history.any { it.pinKey() in archived } }
    val searchFocus = remember { FocusRequester() }
    fun closeSearch() {
        searching = false
        query = ""
    }
    var focusOnOpen by remember { mutableStateOf(false) }
    var anchor by rememberSaveable(bridgeId) { mutableStateOf("") }
    var anchorY by rememberSaveable(bridgeId) { mutableIntStateOf(0) }
    var anchorIndex by rememberSaveable(bridgeId) { mutableIntStateOf(0) }
    var highlight by remember { mutableStateOf("") }
    var openedMember by rememberSaveable(bridgeId) { mutableStateOf("") }
    var openedOffset by rememberSaveable(bridgeId) { mutableIntStateOf(0) }
    // 只消费上一次离开页面时保存的位置。点按、状态更新和刷新不触发回滚。
    var returningMember by remember(bridgeId) { mutableStateOf(openedMember) }
    if (returningMember.isNotEmpty() && tabIdx == 0 && listReady) {
        val position = sections.locateSession(returningMember)
        SideEffect {
            if (position != null) {
                val (index, row) = position
                // RefreshListColumn 顶部留白和可选的错误提示各占一行。
                val leading = if (error.isNullOrBlank()) 1 else 2
                sessionsListState.requestScrollToItem(leading + index, -openedOffset)
                highlight = "s::${row.sid}"
            }
            openedMember = ""
            returningMember = ""
        }
    }
    val headers = 1 + (if (error.isNullOrBlank()) 0 else 1) + (if (hiddenHistoryCount > 0) 1 else 0)
    fun openEntry(entry: HistoryEntity) {
        if (tabIdx == 1) {
            val key = entry.branchKey()
            val i = historyAnchorIndex(groups, key, 0)
            anchor = groups.getOrNull(i)?.main?.branchKey() ?: key
            anchorIndex = i
            anchorY = historyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == anchor }?.offset ?: 0
        }
        val live = liveByKey[entry.historyKey()]
        if (live != null && entry.relation != "subagent") onClickSession(live)
        else onClickHistory(entry)
    }
    // 恢复时等待正文结果，避免先按不完整列表定位。只有主动修改条件才回顶。
    val conditions = listOf(tabIdx, showArchived, term, days, recent, project, tool, group)
    var previous by remember { mutableStateOf(conditions) }
    val returning = remember { anchor }
    LaunchedEffect(conditions) {
        if (previous != conditions) {
            val old = previous
            previous = conditions
            revealedKey = null
            anchor = ""
            if (old[0] == tabIdx) {
                if (tabIdx == 0) sessionsListState.scrollToItem(0) else historyListState.scrollToItem(0)
            }
        }
    }
    LaunchedEffect(returning, pending, groups, headers) {
        if (returning.isEmpty() || anchor != returning || pending || groups.isEmpty()) return@LaunchedEffect
        val i = historyAnchorIndex(groups, returning, anchorIndex)
        historyListState.scrollToItem(headers + i, -anchorY)
        highlight = returning
        anchor = ""
    }
    LaunchedEffect(highlight) {
        if (highlight.isNotEmpty()) { kotlinx.coroutines.delay(1500); highlight = "" }
    }
    LaunchedEffect(sessionsListState.isScrollInProgress) {
        if (sessionsListState.isScrollInProgress) revealedKey = null
    }
    LaunchedEffect(historyListState.isScrollInProgress) {
        if (historyListState.isScrollInProgress) revealedKey = null
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, tabIdx) {
        if (tabIdx != 1) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = ZonedDateTime.now()
                today = now.toLocalDate()
                val midnight = today.plusDays(1).atStartOfDay(now.zone)
                kotlinx.coroutines.delay((midnight.toInstant().toEpochMilli() - now.toInstant().toEpochMilli()).coerceAtLeast(1L))
            }
        }
    }

    val historyRow: @Composable (HistoryEntity, HistoryGroup?, String?) -> Unit = { h, family, groupId ->
        val rowKey = "h::${h.branchKey()}"
        val rowColor by animateColorAsState(when {
            highlight == h.branchKey() -> MaterialTheme.colorScheme.secondaryContainer
            groupId == null -> MaterialTheme.colorScheme.background
            else -> MaterialTheme.colorScheme.surface
        })
        SwipeRevealActionRow(
            revealed = revealedKey == rowKey,
            actionLabel = tr(R.string.docklet_remove),
            actionContentDescription = tr(R.string.docklet_remove_history, h.convId),
            actionIcon = Icons.Rounded.VisibilityOff,
            actionContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            actionContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            backgroundColor = rowColor,
            onRevealChange = { open ->
                revealedKey = if (open) rowKey else if (revealedKey == rowKey) null else revealedKey
            },
            onClick = {
                DockletHaptics.click(view)
                relatedKey = null
                openEntry(h)
            },
            onLongClick = {
                relatedKey = null
                sheetHistory = h
            },
            onAction = {
                revealedKey = null
                onDeleteHistory(h)
            },
        ) {
            HistoryRowContent(
                entry = h,
                displayTitle = title(h),
                query = term,
                hit = hits[h.convId],
                projectBadge = owners[h.memberKey()].takeIf { tabIdx == 1 || term.isNotEmpty() },
                restoreStatus = restoreStatus(h),
                online = online,
                activity = if (groupId != null && relatedGroup?.tasks?.any { it.history == h && it.running } == true)
                    SessionLiveActivity(SessionActivityState.WORKING)
                else liveByKey[h.historyKey()]?.let { sessionActivities[it.sid] ?: it.toFallbackActivity() },
                sourceName = if (h.parentId.isBlank() || h.parentId == groupId) null
                    else sources[h.historyKey(h.parentId)]?.let { title(it) } ?: h.parentId.take(12),
                showRelation = groupId == null,
                today = today,
                count = family?.related?.size ?: 0,
                running = family?.let(::runningChildren) ?: 0,
                avatarSid = liveByKey[h.historyKey()]?.sid.orEmpty(),
                onOpenRelated = {
                    DockletHaptics.tick(view)
                    revealedKey = null
                    relatedKey = h.branchKey()
                },
            )
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            SearchBarTransition(searching) { isSearching ->
                if (isSearching) {
                    LaunchedEffect(searching) {
                        if (searching && focusOnOpen) { searchFocus.requestFocus(); focusOnOpen = false }
                    }
                    DockletTopSearchBar(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = if (tabIdx == 1) tr(R.string.docklet_search_titles_projects_and_synced_content) else tr(R.string.docklet_search_sessions_projects_or_paths),
                        onClose = { closeSearch() },
                        focusRequester = searchFocus,
                    )
                } else {
                    TopAppBar(
                        expandedHeight = TopBarHeight,
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                        ),
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (stats != null && !isDemo) {
                                    WorkstationTitle(bridgeId, bridgeName, online, stats)
                                } else {
                                    Text(bridgeName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (isDemo) DemoTag()
                                }
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = {
                                DockletHaptics.tick(view)
                                when {
                                    tabIdx == 1 && showArchived -> showArchived = false
                                    else -> onBack()
                                }
                            }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = tr(R.string.docklet_back))
                            }
                        },
                        actions = {
                            if (onOpenGroups != null) TopBarActionButton(
                                icon = ActionIcons.Groups,
                                contentDescription = tr(dev.ddgrcf.docklet.groups.R.string.group_title),
                                onClick = onOpenGroups,
                                strongHaptic = true,
                            )
                            if (tabIdx == 0) {
                                IconButton(
                                    onClick = {
                                        DockletHaptics.tick(view)
                                        if (projectDialog is ProjectDialog.Create) projectDialog = null
                                        revealedKey = null
                                        setBoardView(!boardView)
                                    },
                                    modifier = Modifier.semantics {
                                        selected = boardView
                                    },
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (boardView) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                                else Color.Transparent,
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = ActionIcons.Kanban,
                                            contentDescription = tr(if (boardView) R.string.docklet_project_view else R.string.docklet_board_view),
                                            tint = if (boardView) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(DockletIconTokens.TopBarAction),
                                        )
                                        if (!boardView && hasAttentionSessions) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(top = 5.dp, end = 5.dp)
                                                    .size(6.dp)
                                                    .background(DockletThemeExtras.colors.warning, CircleShape),
                                            )
                                        }
                                    }
                                }
                            } else {
                                if (hasArchive || showArchived) {
                                    TopBarActionButton(
                                        icon = if (showArchived) WorkspaceIcons.Unarchive else WorkspaceIcons.Archive,
                                        contentDescription = if (showArchived) tr(R.string.docklet_back_to_history) else tr(R.string.docklet_view_archive),
                                        tint = if (showArchived) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        iconSize = DockletIconTokens.TopBarFullGridAction,
                                        onClick = { showArchived = !showArchived },
                                    )
                                }
                                RefreshIconButton(
                                    refreshing = toolbarRefreshing,
                                    enabled = !pullRefreshing,
                                    contentDescription = tr(R.string.docklet_refresh),
                                    onClick = {
                                        DockletHaptics.tick(view)
                                        refreshFromToolbar = true
                                        onRefresh()
                                    },
                                )
                            }
                            TopBarActionButton(
                                icon = ActionIcons.Search,
                                contentDescription = tr(R.string.docklet_search_sessions),
                                onClick = {
                                    if (projectDialog is ProjectDialog.Create) projectDialog = null
                                    focusOnOpen = true
                                    searching = true
                                },
                            )
                        },
                    )
                }
            }
        },
        floatingActionButton = {
            if (!searching && projectDialog == null) {
                FloatingActionButton(
                    onClick = {
                        DockletHaptics.click(view)
                        showStartSheet = true
                    },
                    shape = ProjectTileShape,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    elevation = FloatingActionButtonDefaults.elevation(
                        defaultElevation = 1.dp,
                        pressedElevation = 2.dp,
                        focusedElevation = 1.dp,
                        hoveredElevation = 2.dp,
                    ),
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = tr(R.string.docklet_new_session_2),
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(
                selectedTabIndex = tabIdx,
                contentColor = MaterialTheme.colorScheme.secondary,
                indicator = {
                    TabRowDefaults.PrimaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabIdx, matchContentSize = true),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                },
                containerColor = MaterialTheme.colorScheme.background,
                divider = { HairlineDivider() },
            ) {
                Tab(
                    selectedContentColor = MaterialTheme.colorScheme.secondary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selected = tabIdx == 0,
                    onClick = {
                        if (tabIdx != 0) DockletHaptics.tick(view)
                        tabIdx = 0
                    },
                    text = { Text(tr(R.string.docklet_sessions, matches.first.size)) },
                )
                Tab(
                    selectedContentColor = MaterialTheme.colorScheme.secondary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selected = tabIdx == 1,
                    onClick = {
                        if (tabIdx != 1) DockletHaptics.tick(view)
                        tabIdx = 1
                    },
                    text = {
                        Text(
                            text = if (showArchived) tr(R.string.docklet_archived_2, groups.size) else tr(R.string.docklet_all_history, groups.size),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
            (boundDialog as? ProjectDialog.Create)?.let { prompt ->
                CreateProjectRow(projects, prompt.include, { next ->
                    saveProjects(next)
                    projectDialog = null
                    if (prompt.include == null) tabIdx = 0
                }) { projectDialog = null }
            }
            if (tabIdx == 1) {
                HistoryFilters(projects, group, { group = it }, visibleHistory, recent, days, project, tool,
                    { recent = it }, { days = it }, { project = it }, { tool = it })
                if (lookup.isNotBlank()) {
                    Text(when {
                        pending -> tr(R.string.docklet_searching_synced_content)
                        failed -> tr(R.string.docklet_content_search_failed_showing_title_and)
                        else -> tr(R.string.docklet_local_matches, groups.size, groups.count { it.main.convId in hits })
                    }, Modifier.padding(start = 18.dp, end = 18.dp, bottom = 6.dp),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            androidx.activity.compose.BackHandler(enabled = !searching && tabIdx == 1 && showArchived) { showArchived = false }
            if (searching) {
                androidx.activity.compose.BackHandler { closeSearch() }
                val onSessionsEmpty = tabIdx == 0 && matches.first.isEmpty() && (sessions.isNotEmpty() || !loading)
                val onHistoryEmpty = tabIdx == 1 && matches.second.isEmpty() && (history.isNotEmpty() || (!loading && !syncingHistory))
                if (!pending && !failed && query.isNotBlank() && error.isNullOrBlank() && (onSessionsEmpty || onHistoryEmpty)) {
                    val otherCount = if (tabIdx == 0) groups.size else matches.first.size
                    val otherLabel = if (tabIdx == 1) tr(R.string.docklet_sessions_2) else if (showArchived) tr(R.string.docklet_archived) else tr(R.string.docklet_all_history_2)
                    EmptyStateView(
                        icon = ActionIcons.Search,
                        title = tr(R.string.docklet_no_matching_sessions),
                        subtitle = if (otherCount > 0) {
                            quantity(R.plurals.docklet_no_results_in_this_tab_but, otherCount, otherLabel)
                        } else {
                            tr(R.string.docklet_try_different_keywords_or_clear_the)
                        },
                        actionLabel = if (otherCount > 0) tr(R.string.docklet_view_2, otherLabel, otherCount) else tr(R.string.docklet_clear_search),
                        onAction = if (otherCount > 0) {
                            {
                                DockletHaptics.tick(view)
                                tabIdx = if (tabIdx == 0) 1 else 0
                            }
                        } else {
                            { query = "" }
                        },
                    )
                }
            }
            if (tabIdx == 1 && filtered && matches.second.isEmpty() && query.isBlank() && !loading) {
                EmptyStateView(icon = Icons.Rounded.History, title = if (recent) tr(R.string.docklet_no_recently_viewed_conversations) else tr(R.string.docklet_no_matching_conversations),
                    subtitle = tr(R.string.docklet_try_another_date_project_or_tool), actionLabel = tr(R.string.docklet_clear_filter), onAction = { resetFilters() })
            } else if (tabIdx == 1 && history.isNotEmpty() && matches.second.isEmpty() && query.isBlank()) {
                EmptyStateView(
                    icon = if (showArchived) WorkspaceIcons.Archive else Icons.Rounded.History,
                    title = if (showArchived) tr(R.string.docklet_no_archived_sessions) else tr(R.string.docklet_history_archived),
                    subtitle = if (showArchived) tr(R.string.docklet_long_press_any_history_item_to) else tr(R.string.docklet_archived_history_is_available_in_the),
                    actionLabel = if (showArchived) tr(R.string.docklet_back_to_history) else tr(R.string.docklet_view_archive),
                    onAction = { showArchived = !showArchived },
                )
            }
            if (startingSession) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = tr(R.string.docklet_starting_session),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            PullToRefreshBox(
                isRefreshing = pullRefreshing && !toolbarRefreshing,
                onRefresh = {
                    if (!pullRefreshing) {
                        refreshFromToolbar = false
                        onRefresh()
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth().then(gesture),
            ) {
                if (tabIdx == 0 && !listReady) {
                    // 暂不挂载列表，避免把工程当空组置顶，或用占位行覆盖已保存的滚动位置。
                    ListRowSkeleton(count = 4)
                } else if (tabIdx == 0) {
                    RefreshListColumn(
                        state = sessionsListState,
                        showProgress = !pullRefreshing && (loading || startingSession),
                    ) {
                        if (!error.isNullOrBlank()) {
                            item {
                                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                                    ErrorBanner(error, actionLabel = tr(R.string.docklet_retry), onAction = onRefresh)
                                }
                            }
                        }
                        when {
                            sessions.isEmpty() && projects.isEmpty() && query.isBlank() && error.isNullOrBlank() -> {
                                item {
                                    EmptyStateView(
                                        icon = TerminalIcon,
                                        title = tr(R.string.docklet_no_running_sessions),
                                        subtitle = if (tools.isNotEmpty()) {
                                            tr(R.string.docklet_create_a_session_or_continue_a)
                                        } else {
                                            tr(R.string.docklet_no_running_sessions_detected)
                                        },
                                        actionLabel = if (tools.isNotEmpty()) tr(R.string.docklet_new_session_2) else null,
                                        onAction = if (tools.isNotEmpty()) {
                                            { showStartSheet = true }
                                        } else null,
                                    )
                                }
                            }
                            sessions.isNotEmpty() || projects.isNotEmpty() -> {
                                fun LazyListScope.conversations(
                                    rows: List<SessionEntity>,
                                    folder: ConversationProject? = null,
                                    motion: FolderMotion? = null,
                                    showProjectName: Boolean = false,
                                ) {
                                    itemsIndexed(
                                        rows,
                                        key = { _, it -> it.sid },
                                        contentType = { _, _ -> "live_session" },
                                    ) { idx, s ->
                                        val rowKey = "s::${s.sid}"
                                        val family = sessionGroups[s.liveKey()]
                                        val rowColor by animateColorAsState(
                                            if (highlight == rowKey) MaterialTheme.colorScheme.secondaryContainer
                                            else MaterialTheme.colorScheme.background,
                                            tween(220),
                                        )
                                        Box(Modifier.animateItem(
                                            placementSpec = if (folding.isEmpty()) tween(350, easing = ProjectEasing) else null,
                                            fadeInSpec = if (motion == null) tween(210) else null,
                                            fadeOutSpec = if (motion == null) tween(200) else null,
                                        ).revealMember(motion, idx).departure(drag, s.sid).projectFrame(
                                            drag, s.sid, folder, last = idx == rows.lastIndex,
                                        )) {
                                            SwipeRevealActionRow(
                                                revealed = revealedKey == rowKey,
                                                backgroundColor = rowColor,
                                                actionLabel = if (s.live) null else tr(R.string.docklet_remove),
                                                actionContentDescription = if (s.sid.isDesktopLink()) tr(R.string.desktop_detach) else if (s.live) tr(R.string.docklet_stop_session, s.sid) else tr(R.string.docklet_remove_session, s.sid),
                                                actionIcon = if (s.sid.isDesktopLink()) Icons.Rounded.LinkOff else if (s.live) SessionStopStyle.icon else Icons.Rounded.DeleteOutline,
                                                actionContainerColor = if (s.live) SessionStopStyle.background else MaterialTheme.colorScheme.error,
                                                actionContentColor = if (s.live) SessionStopStyle.foreground else MaterialTheme.colorScheme.onError,
                                                onRevealChange = { open ->
                                                    revealedKey = if (open) rowKey else if (revealedKey == rowKey) null else revealedKey
                                                },
                                                onClick = {
                                                    DockletHaptics.click(view)
                                                    openedMember = s.memberKey()
                                                    openedOffset = sessionsListState.layoutInfo.visibleItemsInfo
                                                        .firstOrNull { it.key == s.sid }?.offset ?: 0
                                                    onClickSession(s)
                                                },
                                                onLongClick = {
                                                    if (!boardView && drag.tracking) drag.lift(DraggedRow(s), sessionsListState, blocks, expanded) else sheetSession = s
                                                },
                                                onAction = {
                                                    revealedKey = null
                                                    if (s.live) {
                                                        pendingStopSession = s
                                                    } else {
                                                        onDeleteSession(s)
                                                    }
                                                },
                                            ) {
                                                SessionItemRow(
                                                    session = s,
                                                    online = online,
                                                    activity = sessionActivities[s.sid] ?: s.toFallbackActivity(),
                                                    displayTitle = display(s),
                                                    projectLabel = if (showProjectName) owners[s.memberKey()]?.name else null,
                                                    relatedCount = family?.count ?: 0,
                                                    running = family?.let(::runningChildren) ?: 0,
                                                    onOpenRelated = {
                                                        DockletHaptics.tick(view)
                                                        revealedKey = null
                                                        relatedKey = family?.main?.branchKey()
                                                    },
                                                )
                                            }
                                            MergeMark(drag, s)
                                        }
                                        if (folder == null && idx == rows.lastIndex) HairlineDivider()
                                    }
                                }
                                if (boardView && term.isBlank()) {
                                    val hasActiveLanes = boardLanes.attention.isNotEmpty() ||
                                        boardLanes.running.isNotEmpty() ||
                                        boardLanes.done.isNotEmpty()
                                    if (boardLanes.attention.isNotEmpty()) {
                                        item(key = "board:attention") {
                                            BoardSectionHeader(
                                                dotColor = DockletThemeExtras.colors.warning,
                                                title = tr(R.string.docklet_board_attention),
                                                count = boardLanes.attention.size,
                                            )
                                        }
                                        conversations(boardLanes.attention, showProjectName = true)
                                    }
                                    if (boardLanes.running.isNotEmpty()) {
                                        item(key = "board:running") {
                                            BoardSectionHeader(
                                                dotColor = DockletThemeExtras.colors.runningDot,
                                                title = tr(R.string.docklet_board_running),
                                                count = boardLanes.running.size,
                                            )
                                        }
                                        conversations(boardLanes.running, showProjectName = true)
                                    }
                                    if (boardLanes.done.isNotEmpty()) {
                                        item(key = "board:done") {
                                            BoardSectionHeader(
                                                dotColor = MaterialTheme.colorScheme.primary,
                                                title = tr(R.string.docklet_board_done),
                                                count = boardLanes.done.size,
                                            )
                                        }
                                        conversations(boardLanes.done, showProjectName = true)
                                    }
                                    if (boardLanes.idle.isNotEmpty()) {
                                        val idleExpanded = !hasActiveLanes || boardIdleExpanded
                                        item(key = "board:idle") {
                                            if (hasActiveLanes) {
                                                BoardIdleCollapseHeader(
                                                    expanded = idleExpanded,
                                                    count = boardLanes.idle.size,
                                                    onClick = {
                                                        DockletHaptics.tick(view)
                                                        boardIdleExpanded = !boardIdleExpanded
                                                    },
                                                )
                                            } else {
                                                BoardSectionHeader(
                                                    dotColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                                    title = tr(R.string.docklet_board_idle),
                                                    count = boardLanes.idle.size,
                                                )
                                            }
                                        }
                                        if (idleExpanded) {
                                            conversations(boardLanes.idle, showProjectName = true)
                                        }
                                    }
                                } else for ((block, header, open) in sections) {
                                    val (folder, rows) = block
                                    if (folder == null) {
                                        if (header) item {
                                            Text(tr(R.string.docklet_ungrouped),
                                                Modifier.fillMaxWidth().semantics { heading() }
                                                    .padding(start = 18.dp, top = 14.dp, bottom = 5.dp),
                                                style = MaterialTheme.typography.labelLarge, fontSize = 13.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        conversations(rows)
                                        continue
                                    }
                                    val motion = folding[folder.id]
                                    val hasRows = rows.isNotEmpty()
                                    val key = "folder:${folder.id}"
                                    item(key = key) {
                                        Box(Modifier.animateItem(
                                            placementSpec = if (folding.isEmpty()) tween(350, easing = ProjectEasing) else null,
                                            fadeInSpec = tween(260), fadeOutSpec = tween(240),
                                        ).departure(drag, key).projectFrame(drag, key, folder, last = !open && motion == null)) {
                                            ProjectFolder(folder, rows, open, sessionActivities, onOpen = {
                                                if (!hasRows) { resetFilters(); group = folder.id; showArchived = false; tabIdx = 1 }
                                                else toggleFolder(folder.id)
                                            }, onMenu = { projectDialog = ProjectDialog.Actions(folder.id) }, onLongPress = {
                                                if (drag.tracking) drag.lift(DraggedRow(null, ProjectBlock(folder, rows)), sessionsListState, blocks, expanded)
                                                else projectDialog = ProjectDialog.Actions(folder.id)
                                            }, motion = motion, online = online)
                                        }
                                    }
                                    if (motion != null || open) {
                                        conversations(rows, folder, motion)
                                    }
                                }
                            }
                        }
                    }
                    drag.source?.let { source ->
                        ProjectDragPreview(drag, sessionsListState, owners.containsKey(source.key)) {
                            val row = source.session
                            if (row != null) SessionItemRow(row, sessionActivities[row.sid] ?: row.toFallbackActivity(), display(row), online = online)
                            else source.block?.let { block ->
                                ProjectFolder(requireNotNull(block.folder), block.rows, block.folder.id in expanded, sessionActivities, {}, {}, {}, online = online)
                            }
                        }
                    }
                } else {
                    RefreshListColumn(
                        state = historyListState,
                        showProgress = !pullRefreshing && (syncingHistory || startingSession),
                    ) {
                        if (!error.isNullOrBlank()) {
                            item {
                                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                                    ErrorBanner(error, actionLabel = tr(R.string.docklet_retry), onAction = onRefresh)
                                }
                            }
                        }
                        if (hiddenHistoryCount > 0) {
                            item(key = "hidden-history-banner") {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = quantity(R.plurals.docklet_history_items_hidden, hiddenHistoryCount),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(
                                            onClick = {
                                                DockletHaptics.tick(view)
                                                onRestoreHiddenHistory()
                                            },
                                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                        ) {
                                            Text(tr(R.string.docklet_restore_all))
                                        }
                                    }
                                }
                                HairlineDivider()
                            }
                        }
                        when {
                            (loading || syncingHistory) && history.isEmpty() -> {
                                item {
                                    ListRowSkeleton(count = 4)
                                }
                            }
                            history.isEmpty() && query.isBlank() && error.isNullOrBlank() -> {
                                item {
                                    EmptyStateView(
                                        icon = Icons.Rounded.History,
                                        title = tr(R.string.docklet_no_history),
                                        subtitle = tr(R.string.docklet_no_structured_ai_session_history_found),
                                    )
                                }
                            }
                            history.isNotEmpty() -> {
                                itemsIndexed(
                                    groups,
                                    key = { _, group -> group.main.branchKey() },
                                    contentType = { _, _ -> "history_entry" },
                                ) { idx, group ->
                                    historyRow(group.main, group, null)
                                    SessionRowDivider(last = idx == groups.lastIndex)
                                }
                            }
                        }
                    }
                    if (!recent) HistoryDateHandle(historyListState, groups, headers)
                }
            }
        }
    }

    when (val prompt = boundDialog) {
        is ProjectDialog.Actions -> projects.find { it.id == prompt.id }?.let { folder ->
            ProjectActions(folder, projects, { projectDialog = ProjectDialog.Members(folder.id) }, ::saveProjects) {
                projectDialog = null
            }
        }
        is ProjectDialog.Move -> MoveToProject(projects, prompt.key,
            { projectDialog = ProjectDialog.Create(prompt.key) }, ::saveProjects) { projectDialog = null }
        is ProjectDialog.Create -> Unit // 输入框位于标签页下方。
        is ProjectDialog.Members -> {
            val choices = remember(namedSessions, namedHistory) {
                buildMap {
                    namedSessions.forEach { s -> put(s.memberKey(), display(s)) }
                    namedHistory.forEach { h -> putIfAbsent(h.memberKey(), title(h)) }
                }
            }
            ProjectMembers(projects, prompt, choices, bindings, ::saveProjects) { projectDialog = null }
        }
        null -> Unit
    }

    pendingStopSession?.let { target ->
        AlertDialog(
            containerColor = MaterialTheme.colorScheme.surface,
            onDismissRequest = { pendingStopSession = null },
            title = { Text(tr(if (target.sid.isDesktopLink()) R.string.desktop_detach else R.string.docklet_stop_and_remove_session)) },
            text = { Text(if (target.sid.isDesktopLink()) tr(R.string.desktop_detach_hint)
                else tr(R.string.docklet_this_will_stop_the_locally_running, target.displayName())) },
            confirmButton = {
                TextButton(
                    onClick = {
                        DockletHaptics.heavy(view)
                        pendingStopSession = null
                        onDeleteSession(target)
                    },
                ) {
                    if (target.sid.isDesktopLink()) Text(tr(R.string.desktop_detach))
                    else Text(tr(R.string.docklet_stop_and_remove), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingStopSession = null }) { Text(tr(R.string.docklet_cancel)) }
            },
        )
    }

    if (avatars != null) editingAvatar?.let { target ->
        // 只跟进临时会话的首次转正。正式会话始终按原 ID 编辑，即使 sid 后来被复用。
        val row = bySid[target.sid]?.takeIf { it.bridgeId == bridgeId && it.tool == target.tool }
        if (target.conversation.isBlank() && row == null) {
            LaunchedEffect(target) { editingAvatar = null }
            return@let
        }
        val convId = target.conversation.ifBlank { row?.convId.orEmpty() }
        val key = rememberAvatarSession(avatars, target.tool, convId, target.sid)
        if (key != target.key) {
            LaunchedEffect(key) { editingAvatar = AvatarSession(target.tool, convId, target.sid) }
        }
        val live = remember(bridgeId, key) { AgentAvatarHub.controller(bridgeId, key) }
        CompositionLocalProvider(LocalSessionAvatarKey provides key, LocalAgentAvatarController provides live) {
            EditSessionAvatar(target.tool) { editingAvatar = null }
        }
    }

    rename?.let { RenameConversationSheet(bridgeId, it) { rename = null } }

    sheetSession?.let { selected ->
        val s = bindings.resolve(selected)
        if (s !== selected) SideEffect { sheetSession = s }
        val activity = if (s.live) sessionActivities[s.sid] ?: s.toFallbackActivity() else null
        ActionSheet(
            onDismissRequest = { sheetSession = null },
            title = display(s),
            subtitle = s.cwd,
            icon = { SessionMenuIcon(s.tool, s.convId.orEmpty(), s.sid, activity = activity, online = online && s.live) },
            status = {
                if (activity != null) SessionActivityBadge(activity, compact = true, details = true)
            },
        ) {
            SheetActionRow(
                icon = ActionIcons.Pin,
                label = if (s.pinKey() in pinned) tr(R.string.docklet_unpin) else tr(R.string.docklet_pin_session),
                onClick = {
                    val wasPinned = s.pinKey() in pinned
                    togglePin(s.pinKey())
                    sheetSession = null
                    showNotice(if (wasPinned) tr(R.string.docklet_unpinned) else tr(R.string.docklet_session_pinned))
                },
            )
            if (!isDemo) RenameConversationAction(s.tool, s.convId, s.sid, s.cwd, display(s)) {
                sheetSession = null
                rename = it
            }
            ProjectMoveAction(owners[s.memberKey()]) {
                sheetSession = null
                projectDialog = ProjectDialog.Move(s.memberKey())
            }
            if (avatars != null && s.bridgeId == bridgeId) {
                AvatarEditAction(s.tool, s.convId.orEmpty(), s.sid) {
                    sheetSession = null
                    editingAvatar = it
                }
            }
            SheetActionRow(
                icon = ActionIcons.Copy,
                label = tr(R.string.docklet_copy_session_id),
                onClick = {
                    clipboard.setText(AnnotatedString(s.sid))
                    sheetSession = null
                    showNotice(tr(R.string.docklet_session_id_copied))
                },
            )
            if (s.live && !s.sid.isDesktopLink() && (tools.isNotEmpty() || sessions.any { it.live && it.sid != s.sid })) {
                SheetActionRow(
                    icon = Icons.Rounded.SwapHoriz,
                    label = tr(R.string.docklet_hand_off_to_another_agent),
                    onClick = {
                        sheetSession = null
                        handoverSource = s
                    },
                )
            }
            SheetActionRow(
                icon = if (s.sid.isDesktopLink()) Icons.Rounded.LinkOff else Icons.Rounded.DeleteOutline,
                label = if (s.sid.isDesktopLink()) tr(R.string.desktop_detach) else if (s.live) tr(R.string.docklet_stop_and_remove_session_2) else tr(R.string.docklet_remove_from_list),
                destructive = !s.sid.isDesktopLink(),
                onClick = {
                    sheetSession = null
                    if (s.live) {
                        pendingStopSession = s
                    } else {
                        onDeleteSession(s)
                    }
                },
            )
        }
    }

    handoverSource?.let { s ->
        val resolvedTitle: (SessionEntity) -> String = { o ->
            display(o)
        }
        HandoverBottomSheet(
            sourceTool = s.tool,
            sourceSessionId = s.sid,
            sourceTitle = resolvedTitle(s),
            sourceCwd = s.cwd,
            availableTools = tools,
            otherSessions = sessions.filter { it.live && it.sid != s.sid }
                .map { it.copy(title = resolvedTitle(it)) },
            busy = handoverBusy,
            onDismiss = { handoverSource = null },
            onSubmit = { targetTool, targetSid, note, includeCtx ->
                handoverSource = null
                onHandoverSession(s.sid, targetTool, targetSid, note, includeCtx)
            },
        )
    }

    relatedGroup?.let { group ->
        val byRelation = remember(group.related) {
            group.related.groupBy({ it.relation }, { BackgroundTask(it.convId, it.title.orEmpty(), BackgroundTaskStatus.READ_ONLY, it) })
        }
        ConversationListSheet(
            title = tr(R.string.docklet_related_sessions),
            sessionTitle = title(group.main),
            closeLabel = tr(R.string.docklet_close_associated_sessions),
            onDismiss = { relatedKey = null; revealedKey = null },
            sections = listOf(
                tr(R.string.docklet_current_turn_tasks) to group.tasks.filter { it.history == null },
                "Fork" to byRelation["fork"].orEmpty(),
                tr(R.string.docklet_subtask_read_only) to byRelation["subagent"].orEmpty(),
            ),
            key = { it.history?.branchKey() ?: "task:${it.id}" },
        ) { task ->
            val entry = task.history
            if (entry == null) TaskRow(task) { openEntry(it) }
            else historyRow(entry, null, group.main.convId)
        }
    }

    sheetHistory?.let { h ->
        if (history.none { it.convId == h.convId && it.tool == h.tool }) {
            LaunchedEffect(h) { sheetHistory = null }
            return@let
        }
        val live = liveByKey[h.historyKey()]
        val activity = live?.let { sessionActivities[it.sid] ?: it.toFallbackActivity() }
        val restore = restoreStatus(h)
        ActionSheet(
            onDismissRequest = { sheetHistory = null },
            title = title(h),
            subtitle = h.cwd,
            icon = {
                SessionMenuIcon(
                    tool = h.tool,
                    conversation = h.convId,
                    sid = live?.sid.orEmpty(),
                    activity = activity,
                    restoreStatus = restore,
                    online = online,
                )
            },
            status = {
                SessionActivityBadge(
                    activity,
                    restore = restore,
                    compact = true,
                    details = true,
                )
            },
        ) {
            SheetActionRow(
                icon = ActionIcons.Pin,
                label = if (h.pinKey() in pinned) tr(R.string.docklet_unpin) else tr(R.string.docklet_pin_session),
                onClick = {
                    val wasPinned = h.pinKey() in pinned
                    togglePin(h.pinKey())
                    sheetHistory = null
                    showNotice(if (wasPinned) tr(R.string.docklet_unpinned) else tr(R.string.docklet_session_pinned))
                },
            )
            if (!isDemo) RenameConversationAction(h.tool, h.convId, live?.sid, h.cwd, title(h)) {
                sheetHistory = null
                rename = it
            }
            ProjectMoveAction(owners[h.memberKey()]) {
                sheetHistory = null
                projectDialog = ProjectDialog.Move(h.memberKey())
            }
            if (avatars != null && h.bridgeId == bridgeId) {
                AvatarEditAction(h.tool, h.convId, live?.sid.orEmpty()) {
                    sheetHistory = null
                    editingAvatar = it
                }
            }
            SheetActionRow(
                icon = if (tabIdx == 1 && showArchived) WorkspaceIcons.Unarchive else WorkspaceIcons.Archive,
                label = if (tabIdx == 1 && showArchived) tr(R.string.docklet_remove_from_archive) else tr(R.string.docklet_archive_history),
                onClick = {
                    val unarchive = tabIdx == 1 && showArchived
                    archived = if (unarchive) archived - h.pinKey() else archived + h.pinKey()
                    prefs.edit().putStringSet("archived", archived).apply()
                    sheetHistory = null
                    showNotice(if (unarchive) tr(R.string.docklet_removed_from_archive) else tr(R.string.docklet_history_archived_2))
                },
            )
            SheetActionRow(
                icon = Icons.Rounded.History,
                label = if (h.resumable && h.relation != "subagent") tr(R.string.docklet_continue_conversation) else tr(R.string.docklet_view_history),
                onClick = {
                    sheetHistory = null
                    openEntry(h)
                },
            )
            SheetActionRow(
                icon = ActionIcons.Copy,
                label = tr(R.string.docklet_copy_conversation_id),
                onClick = {
                    clipboard.setText(AnnotatedString(h.convId))
                    sheetHistory = null
                    showNotice(tr(R.string.docklet_conversation_id_copied))
                },
            )
            SheetActionRow(
                icon = Icons.Rounded.VisibilityOff,
                label = tr(R.string.docklet_remove_from_list),
                subtitle = tr(R.string.docklet_keep_original_files_on_computer),
                destructive = true,
                onClick = {
                    sheetHistory = null
                    onDeleteHistory(h)
                },
            )
        }
    }

    if (showStartSheet) {
        val owner = LocalLifecycleOwner.current
        var checking by remember { mutableStateOf(true) }
        var refreshKey by remember { mutableStateOf(0) }
        val candidates = remember(tools) { tools.filter { it.installed && it.name.lowercase() in quotaTools } }
        val latestQuotas by rememberUpdatedState(toolQuotas)
        val providers = remember(candidates) {
            candidates.map { it.name.trim().lowercase().let { name -> if (name == "agy") "antigravity" else name } }.distinct()
        }
        LaunchedEffect(owner, providers, refreshKey) {
            if (providers.isEmpty()) {
                checking = false
                return@LaunchedEffect
            }
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                var manual = refreshKey != 0
                fun needsRefresh() = providers.any { needsQuotaRefresh(latestQuotas[it], System.currentTimeMillis()) }
                while (true) {
                    if (manual || needsRefresh()) {
                        manual = false
                        checking = true
                        refreshPickerQuotas()
                        for (wait in listOf(3_000L, 10_000L)) {
                            if (!needsRefresh()) break
                            kotlinx.coroutines.delay(wait)
                            if (needsRefresh()) refreshPickerQuotas()
                        }
                    }
                    checking = false
                    kotlinx.coroutines.delay(60_000L)
                }
            }
        }
        StartSessionSheet(
            desktop = desktop,
            canSetAvatar = avatars != null,
            projects = projects,
            tools = tools,
            workspaces = workspaces,
            toolQuotas = toolQuotas,
            checking = checking,
            onRefresh = if (candidates.isEmpty()) null else ({ refreshKey++ }),
            pickedWorkspaceSeq = pickedWorkspaceSeq,
            pickedWorkspaceCwd = pickedWorkspaceCwd,
            onOpenWorkspacePicker = onOpenWorkspacePicker,
            onDismiss = {
                onCloseWorkspacePicker()
                pickedWorkspaceCwd = null
                showStartSheet = false
            },
            onStart = { tool, cwd, projectId, newName, avatar ->
                onCloseWorkspacePicker()
                pickedWorkspaceCwd = null
                showStartSheet = false
                onStartNew(tool, cwd) { sid, convId ->
                    if (avatars != null && avatar != null && sid.isNotBlank()) {
                        avatar.bind(avatars, AvatarSession(tool, convId.orEmpty(), sid))
                    }
                    val stored = projectState.snapshot.projects
                    val folder = if (newName == null) stored.find { it.id == projectId }
                    else stored.find { it.name.equals(newName, ignoreCase = true) }
                        ?: ConversationProject(java.util.UUID.randomUUID().toString(), newName, emptySet())
                    if (folder != null && sid.isNotBlank()) {
                        val key = sessionMemberKey(tool, sid, convId)
                        projectState.save(stored.putProject(folder.copy(members = folder.members + key)))
                    }
                }
            },
        )
        WorkspaceDirectoryPickerDialog(
            state = workspacePicker,
            existingWorkspaces = workspaces,
            onDismiss = onCloseWorkspacePicker,
            onBrowseDir = onBrowseWorkspaceDir,
            onToggleHidden = onToggleWorkspaceHidden,
            onCreateFolder = { folderName, registerAsWorkspace ->
                onCreateWorkspaceFolder(folderName, registerAsWorkspace) { chosen ->
                    pickedWorkspaceCwd = chosen
                    pickedWorkspaceSeq++
                }
            },
            onSelectCurrentDir = {
                onSelectCurrentWorkspace { chosen ->
                    pickedWorkspaceCwd = chosen
                    pickedWorkspaceSeq++
                }
            },
        )
    }
}

@Composable
private fun SessionMenuIcon(
    tool: String,
    conversation: String,
    sid: String,
    activity: SessionLiveActivity? = null,
    restoreStatus: RestoreStatus? = null,
    online: Boolean = true,
) {
    val identities = LocalAgentIdentities.current
    val key = rememberAvatarSession(identities, tool, conversation, sid)
    val menuPhase = avatarPhase(
        activity,
        online = online || activity == null,
        restore = restoreStatus,
    )
    SessionAvatar(
        tool = tool,
        slot = SessionAvatarSlot.MENU_TILE,
        sessionKey = key,
        phase = menuPhase,
        desktopLink = sid.isDesktopLink(),
    )
}

@Composable
private fun ProjectMoveAction(owner: ConversationProject?, onClick: () -> Unit) {
    SheetActionRow(
        icon = owner.symbol.image,
        label = owner?.let { tr(R.string.docklet_change_project, it.name) } ?: tr(R.string.docklet_move_to_project),
        onClick = onClick,
    )
}

@Composable
private fun AvatarEditAction(tool: String, convId: String, sid: String, edit: (AvatarSession) -> Unit) {
    val target = AvatarSession(tool, convId, sid)
    if (target.key.isBlank() || tool.equals("shell", ignoreCase = true)) return
    SheetActionRow(icon = ActionIcons.Smile, label = tr(R.string.agent_avatar_edit)) { edit(target) }
}

private val SessionRowInset = ProjectInset
private val SessionIconGap = ProjectGap
private val SessionLineGap = 2.dp

@Composable
private fun SessionListRow(
    tool: String,
    title: String,
    detail: String,
    activity: SessionLiveActivity?,
    restoreStatus: RestoreStatus? = null,
    relation: String? = null,
    toolDescription: String = tool,
    endPadding: Dp = SessionRowInset,
    query: String = "",
    projectBadge: ConversationProject? = null,
    bodyHit: Boolean = false,
    relatedCount: Int = 0,
    running: Int = 0,
    sessionKey: String = "",
    avatarSid: String = "",
    onOpenRelated: () -> Unit = {},
    online: Boolean,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 68.dp)
            .padding(start = SessionRowInset, end = endPadding, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val identities = LocalAgentIdentities.current
        val avatarKey = rememberAvatarSession(identities, tool, sessionKey, avatarSid)
        val listPhase = avatarPhase(
            activity, online = online || activity == null,
            restore = restoreStatus, children = online && running > 0,
        )
        SessionAvatar(
            tool = tool,
            slot = SessionAvatarSlot.LIST_ROW,
            sessionKey = avatarKey,
            phase = listPhase,
            desktopLink = avatarSid.isDesktopLink(),
            contentDescription = toolDescription,
        )
        Spacer(Modifier.width(SessionIconGap))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(SessionLineGap),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = historyHighlight(title, query),
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!relation.isNullOrBlank()) {
                    val fork = relation == "fork"
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = if (fork) Icons.Rounded.CallSplit else WorkspaceIcons.Tasks,
                        contentDescription = if (fork) "Fork" else tr(R.string.docklet_subtask_3),
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (projectBadge != null) Surface(shape = RoundedCornerShape(6.dp), color = projectColor(projectBadge.tint).copy(alpha = .18f)) {
                    Text(projectBadge.name, Modifier.widthIn(max = 96.dp).padding(horizontal = 6.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(historyHighlight(detail, query), Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (bodyHit) 2 else 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(8.dp))
        if (relatedCount > 0) {
            CompactRippleTarget(
                onClick = onOpenRelated,
                modifier = Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp),
                ripplePadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
            ) {
                RelatedCount(relatedCount, running)
            }
        }
        SessionActivityBadge(activity, restoreStatus)
        trailing()
    }
}

@Composable
private fun SessionItemRow(
    session: SessionEntity,
    activity: SessionLiveActivity,
    displayTitle: String = session.displayName(),
    projectLabel: String? = null,
    relatedCount: Int = 0,
    running: Int = 0,
    onOpenRelated: () -> Unit = {},
    online: Boolean,
) {
    val extras = DockletThemeExtras.colors
    val needsAttention = session.live && (
        activity.state == SessionActivityState.APPROVAL ||
            activity.state == SessionActivityState.INPUT
        )
    val hasError = session.live && activity.state == SessionActivityState.ERROR
    val accentColor = when {
        needsAttention -> extras.warning
        hasError -> MaterialTheme.colorScheme.error
        else -> null
    }
    val baseDetail = historyPreview(session.lastReplyPreview).takeIf { it.isNotBlank() && it != displayTitle } ?: session.cwd
    val detailText = when {
        projectLabel.isNullOrBlank() -> baseDetail
        baseDetail.isBlank() || baseDetail == projectLabel -> projectLabel
        else -> "$projectLabel · $baseDetail"
    }
    Box(
        modifier = Modifier
            .fillMaxWidth(),
    ) {
        if (accentColor != null) {
            Box(Modifier.matchParentSize()) {
                Spacer(Modifier.width(3.dp).fillMaxHeight().padding(vertical = 10.dp)
                    .background(accentColor, RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp)))
            }
        }
        SessionListRow(
            online = online,
            tool = session.tool,
            title = displayTitle,
            detail = if (session.live) detailText else "${tr(R.string.docklet_restore_session)} · $detailText",
            activity = activity.takeIf { session.live },
            relatedCount = relatedCount,
            running = running,
            sessionKey = session.convId.orEmpty(),
            avatarSid = session.sid,
            onOpenRelated = onOpenRelated,
        )
    }
}

private data class BoardSessionLanes(
    val attention: List<SessionEntity>,
    val running: List<SessionEntity>,
    val done: List<SessionEntity>,
    val idle: List<SessionEntity>,
)

@Composable
private fun BoardSectionHeader(
    dotColor: Color,
    title: String,
    count: Int,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { heading() }
            .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(dotColor, CircleShape),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
        )
    }
}

@Composable
private fun BoardIdleCollapseHeader(
    expanded: Boolean,
    count: Int,
    onClick: () -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { heading() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = muted,
                modifier = Modifier.size(16.dp),
            )
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(muted.copy(alpha = 0.65f), CircleShape),
            )
            Text(
                text = tr(R.string.docklet_board_idle),
                style = MaterialTheme.typography.labelLarge,
                fontSize = 13.sp,
                color = muted,
            )
        }
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = muted.copy(alpha = 0.72f),
        )
    }
    if (!expanded) HairlineDivider()
}

/** 关联数量与主会话的活动状态独立，只有子任务明确工作时才标记绿色。 */
@Composable
private fun RelatedCount(count: Int, running: Int, iconSize: Dp = 16.dp) {
    val tint = if (running > 0) DockletThemeExtras.colors.runningDot else MaterialTheme.colorScheme.secondary
    val description = quantity(R.plurals.docklet_view_related_sessions, count)
    val status = if (running > 0) tr(R.string.docklet_running_5, running) else null
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(WorkspaceIcons.Tasks, description, Modifier.size(iconSize).semantics {
            if (status != null) stateDescription = status
        }, tint = tint)
        Text(if (running > 0) "$running/$count" else count.toString(), color = tint,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), maxLines = 1)
    }
}

@Composable
private fun HistoryRowContent(
    entry: HistoryEntity,
    query: String,
    hit: HistoryHit?,
    projectBadge: ConversationProject?,
    displayTitle: String,
    sourceName: String?,
    showRelation: Boolean,
    activity: SessionLiveActivity?,
    restoreStatus: RestoreStatus?,
    today: LocalDate,
    count: Int,
    running: Int,
    avatarSid: String = "",
    onOpenRelated: () -> Unit,
    online: Boolean,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val preview = remember(entry.preview, displayTitle) {
        historyPreview(entry.preview.orEmpty()).takeIf { it.isNotEmpty() && it != displayTitle.trim() }
    }
    val source = sourceName?.let { (if (entry.relation == "fork") tr(R.string.docklet_derived_from_2) else tr(R.string.docklet_parent_2)) + it }
    val folder = if (source == null && preview == null && entry.cwd.isNotBlank()) {
        entry.cwd.trim().trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\').ifBlank { tr(R.string.docklet_root_directory) }
    } else null
    val detail = when {
        source != null && preview != null -> "$source · $preview"
        else -> source ?: preview ?: folder ?: tr(R.string.docklet_no_message_preview)
    }
    SessionListRow(
        online = online,
        running = running,
        tool = entry.tool,
        toolDescription = ToolVisuals.label(entry.tool),
        title = displayTitle,
        detail = hit?.excerpt ?: detail,
        query = query,
        projectBadge = projectBadge,
        bodyHit = hit != null,
        activity = activity,
        restoreStatus = restoreStatus,
        relation = entry.relation.takeIf { showRelation },
        sessionKey = entry.convId,
        avatarSid = avatarSid,
    ) {
        if (activity != null || restoreStatus != null) Spacer(Modifier.width(8.dp))
        val metaStyle = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
        val detailHeight = with(LocalDensity.current) { metaStyle.lineHeight.toDp() }
        val trailingContent: @Composable () -> Unit = {
            Column(
                verticalArrangement = Arrangement.spacedBy(SessionLineGap, Alignment.CenterVertically),
                horizontalAlignment = Alignment.End,
            ) {
                Text(
                    text = historyTime(entry.updatedMs, today),
                    style = metaStyle.copy(lineHeight = MaterialTheme.typography.titleSmall.lineHeight),
                    color = muted,
                    maxLines = 1,
                )
                if (count > 0) {
                    RelatedCount(count, running, minOf(16.dp, detailHeight))
                } else {
                    // 没有关联会话时仍让时间与标题对齐。
                    Spacer(Modifier.height(detailHeight))
                }
            }
        }
        if (count > 0) {
            CompactRippleTarget(
                onClick = onOpenRelated,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                contentAlignment = Alignment.CenterEnd,
                ripplePadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
            ) {
                trailingContent()
            }
        } else {
            Box(
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                trailingContent()
            }
        }
    }
}

internal val quotaTools = setOf("codex", "agy", "antigravity", "claude", "opencode", "devin", "omp", "grok")
internal val sessionQuotaTools = quotaTools + "pi"

/** 创建前只保留内存草稿。房间中的互动与头像在启动成功后一起归到新会话。 */
private class StartAvatarDraft(val key: String, val identity: AgentIdentity, val visit: Visit) {
    fun bind(store: AgentIdentities, session: AvatarSession) {
        if (session.tool != identity.tool || session.key.isBlank()) return
        visit.changes.replace(key, session.key)
        store.save(session.key, identity, visit)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StartSessionSheet(
    desktop: DesktopActions?,
    canSetAvatar: Boolean,
    projects: List<ConversationProject>,
    tools: List<ToolInfo>,
    workspaces: List<Workspace>,
    toolQuotas: Map<String, QuotaInfoUi> = emptyMap(),
    checking: Boolean,
    onRefresh: (() -> Unit)?,
    pickedWorkspaceSeq: Int = 0,
    pickedWorkspaceCwd: String? = null,
    onOpenWorkspacePicker: () -> Unit,
    onDismiss: () -> Unit,
    onStart: (String, String, String?, String?, StartAvatarDraft?) -> Unit,
) {
    var selectedProject by rememberSaveable { mutableStateOf<String?>(null) }
    var draftName by rememberSaveable { mutableStateOf<String?>(null) }
    val name = draftName?.trim()
    val duplicate = name != null && projects.any { it.name.equals(name, ignoreCase = true) }
    val validProject = name == null || (name.isNotBlank() && !duplicate)
    var selectedTool by remember(tools) { mutableStateOf(tools.firstOrNull { it.installed }?.name.orEmpty()) }
    val station = LocalAvatarBridgeId.current
    val drafts = remember(station) { mutableStateMapOf<String, StartAvatarDraft>() }
    val draft = drafts[selectedTool]
    val showAvatar = canSetAvatar && selectedTool.isNotBlank() && !selectedTool.equals("shell", ignoreCase = true)
    var editingAvatar by remember(station, selectedTool) { mutableStateOf(false) }
    var selectedCwd by remember { mutableStateOf(workspaces.firstOrNull()?.cwd ?: "") }
    val view = LocalView.current

    LaunchedEffect(pickedWorkspaceSeq, pickedWorkspaceCwd) {
        val picked = pickedWorkspaceCwd
        if (!picked.isNullOrBlank()) {
            selectedCwd = picked
        }
    }
    LaunchedEffect(workspaces) {
        if (selectedCwd.isBlank() || workspaces.none { it.cwd == selectedCwd }) {
            val fallback = pickedWorkspaceCwd?.takeIf { it.isNotBlank() } ?: workspaces.firstOrNull()?.cwd.orEmpty()
            if (fallback.isNotBlank()) {
                selectedCwd = fallback
            }
        }
    }

    DockletSheet(onDismissRequest = onDismiss) {
        SessionPages(desktop, onDismiss) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                item {
                    if (desktop == null) {
                        Text(tr(R.string.docklet_new_session_2), Modifier.padding(bottom = 12.dp),
                            style = MaterialTheme.typography.titleLarge)
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column {
                            SessionWorkspacePicker(workspaces, selectedCwd, { cwd ->
                                DockletHaptics.tick(view)
                                selectedCwd = cwd
                            }, onOpenWorkspacePicker)
                            HairlineDivider(Modifier.padding(start = 40.dp, end = 14.dp))
                            SessionProjectPicker(projects, selectedProject, draftName != null,
                                select = { selectedProject = it; draftName = null },
                                create = { selectedProject = null; draftName = draftName.orEmpty() })
                        }
                    }
                    if (draftName != null) {
                        val focus = remember { FocusRequester() }
                        LaunchedEffect(focus) { focus.requestFocus() }
                        OutlinedTextField(
                            draftName.orEmpty(), { draftName = it.projectNameInput() },
                            Modifier.fillMaxWidth().padding(top = 6.dp).focusRequester(focus),
                            singleLine = true, label = { Text(tr(R.string.docklet_project_name)) },
                            shape = RoundedCornerShape(14.dp), isError = duplicate,
                            supportingText = if (duplicate) ({ Text(tr(R.string.docklet_a_project_with_this_name_already)) }) else null,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp).defaultMinSize(minHeight = 40.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Text(tr(R.string.docklet_select_agent), Modifier.weight(1f, fill = false),
                                style = MaterialTheme.typography.titleSmall)
                            if (onRefresh != null) RefreshIconButton(
                                refreshing = checking,
                                contentDescription = tr(R.string.docklet_refresh_agent_quota),
                                onClick = onRefresh,
                                iconModifier = Modifier.size(18.dp),
                            )
                        }
                        if (showAvatar) {
                            TextButton(
                                onClick = { DockletHaptics.tick(view); editingAvatar = true },
                                modifier = Modifier.testTag("start_agent_avatar"),
                                contentPadding = PaddingValues(start = 6.dp, end = 2.dp),
                            ) {
                                if (draft == null) Icon(ActionIcons.Smile, null, Modifier.size(18.dp))
                                else SessionAvatar(
                                    tool = selectedTool,
                                    slot = SessionAvatarSlot.DRAFT,
                                    sessionKey = draft.key,
                                    bridgeId = station,
                                    identity = draft.identity,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(tr(if (draft == null) R.string.agent_avatar_set else R.string.agent_avatar_edit),
                                    fontSize = 13.sp)
                            }
                        }
                    }
                }
                items(tools, key = { it.name }) { tool ->
                    val provider = tool.name.trim().lowercase().let { if (it == "agy") "antigravity" else it }
                    StartAgentRow(
                        tool = tool,
                        selected = selectedTool == tool.name,
                        snapshot = toolQuotas[provider],
                        loading = checking && provider in quotaTools,
                    ) {
                        DockletHaptics.tick(view)
                        selectedTool = tool.name
                    }
                }
            }
            HairlineDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        DockletHaptics.confirm(view)
                        onStart("shell", selectedCwd, selectedProject, name, null)
                    },
                    enabled = validProject && selectedCwd.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("start_shell_terminal_button"),
                ) {
                    Icon(TerminalIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr(R.string.docklet_terminal), maxLines = 1, softWrap = false)
                }
                Button(
                    onClick = {
                        DockletHaptics.confirm(view)
                        onStart(selectedTool, selectedCwd, selectedProject, name, draft)
                    },
                    enabled = validProject && selectedTool.isNotBlank() && selectedCwd.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(tr(R.string.docklet_start_session), maxLines = 1, softWrap = false)
                }
            }
        }
    }
    if (showAvatar && editingAvatar) {
        val key = remember(station, selectedTool) { draft?.key ?: "avatar2:draft:${java.util.UUID.randomUUID()}" }
        CompositionLocalProvider(LocalSessionAvatarKey provides key, LocalAgentAvatarController provides null) {
            AgentAvatarEditor(
                original = draft?.identity ?: defaultAgentIdentity(selectedTool),
                hasCustom = draft != null,
                dismiss = { editingAvatar = false },
                save = { updated, visit ->
                    draft?.visit?.changes?.each(visit.changes::add)
                    drafts[selectedTool] = StartAvatarDraft(key, updated, visit)
                    editingAvatar = false
                },
                clear = {
                    drafts.remove(selectedTool)
                    editingAvatar = false
                },
            )
        }
    }
}

private val historyClock = DateTimeFormatter.ofPattern("HH:mm")
private val historyDate = DateTimeFormatter.ofPattern("MM-dd")

internal fun historyTime(ms: Long, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): String {
    if (ms <= 0L) return ""
    val time = Instant.ofEpochMilli(ms).atZone(zone)
    return when (time.toLocalDate()) {
        today -> time.format(historyClock)
        today.minusDays(1) -> tr(R.string.docklet_yesterday_2)
        else -> time.format(historyDate)
    }
}

// Stored previews can end halfway through a Markdown URL. Only clean the display copy.
private val previewLink = Regex("""!?\[([^\]\n]*)\]\((?:[^()\n]++|\([^()\n]*+\))*+\)?""")
private val previewAddress = Regex("""(?:https?://|file:/|content://|(?<!\S)(?:~?/|[A-Za-z]:\\))[^\s，。；！？、]+""", RegexOption.IGNORE_CASE)
private val previewSpace = Regex("""\s+""")

internal fun historyPreview(raw: String): String = raw
    .replace(previewLink) { it.groupValues[1] }
    .replace(previewAddress, "")
    .replace(previewSpace, " ")
    .trim()
