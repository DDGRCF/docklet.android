package dev.ddgrcf.docklet.groups

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.res.stringResource as tr
import dev.ddgrcf.docklet.core.protocol.RpcRemoteException
import dev.ddgrcf.docklet.proto.v1.AgentGroup
import dev.ddgrcf.docklet.proto.v1.AgentGroupRequest
import dev.ddgrcf.docklet.proto.v1.AgentGroupResponse
import dev.ddgrcf.docklet.proto.v1.AgentGroupSession
import dev.ddgrcf.docklet.proto.v1.ErrorCode
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun groupLabel(value: String) = when (value) {
    "answer", "review", "summary" -> tr(R.string.group_replying)
    "stopped" -> tr(R.string.group_stopped)
    "interrupted" -> tr(R.string.group_interrupted)
    else -> ""
}

internal fun agentName(name: String) = name.replaceFirstChar { it.uppercase() }

private enum class TeamEntry { CALENDAR, COMPACTION }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentGroups(
    bridge: String,
    request: suspend (AgentGroupRequest) -> AgentGroupResponse,
    avatars: GroupAvatars,
    messages: GroupMessages,
    layout: GroupLayout,
    action: GroupAction,
    rows: GroupComposerRows,
    attachments: (@Composable (String) -> GroupAttachments)? = null,
    searchFiles: (suspend (cwd: String, query: String) -> List<GroupFileSuggestion>)? = null,
    openSession: (AgentGroupSession) -> Unit = {},
    openLatest: (AgentGroupSession) -> Unit = openSession,
    close: () -> Unit,
) {
    var id by rememberSaveable(bridge) { mutableStateOf("") }
    var snapshot by remember(bridge, id) { mutableStateOf<AgentGroupResponse?>(null) }
    var initialTool by remember(bridge, id) { mutableStateOf<String?>(null) }
    var directInvite by remember(bridge, id) { mutableStateOf(false) }
    var team by remember(bridge, id) { mutableStateOf<TeamEntry?>(null) }
    var editingRoles by remember(bridge, id) { mutableStateOf(false) }
    var editing by remember(bridge, id) { mutableStateOf(false) }
    var busy by remember(bridge, id) { mutableStateOf(false) }
    var offline by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val room = snapshot?.group
    // 即使群版本未变，工作会话也可能刚压缩过，或已滑出统计窗口。
    val sessions = snapshot?.sessions.orEmpty()
    val compactions = remember(room, sessions, offline) {
        if (room == null || offline) emptyList() else room.memberCompactions(sessions)
    }
    val draft = rememberSaveable(bridge, id, saver = GroupDraft.saver(bridge, id)) { GroupDraft() }
    val reading = rememberSaveable(bridge, id, saver = GroupReading.saver(bridge, id)) { GroupReading() }
    val media = if (room != null) attachments?.invoke(room.id) else null
    LaunchedEffect(room, media) {
        if (room != null && draft.acknowledge(room, media)) failed = false
    }
    val scope = key(bridge, id) { rememberCoroutineScope() }
    val channel by rememberUpdatedState(request)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    fun back() {
        if (busy) return
        failed = false
        when {
            editing -> editing = false
            id.isNotEmpty() -> id = ""
            else -> close()
        }
    }
    // 写入与读取互斥，重连仅重新读取。旧页面的响应不能覆盖新群。
    LaunchedEffect(bridge, id, editing, busy, lifecycle) {
        if (busy || editing) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val requested = id
                try {
                    val query = if (id.isEmpty()) AgentGroupRequest(action = "list") else
                        AgentGroupRequest(action = "get", group_id = id, revision = snapshot?.group?.revision ?: 0L)
                    val result = channel(query)
                    ensureActive()
                    if (id != requested) return@repeatOnLifecycle
                    val current = snapshot?.group
                    val next = result.group
                    if (!busy) {
                        when {
                            id.isEmpty() -> snapshot = result
                            next == null && current != null -> snapshot = result.copy(group = current)
                            next != null && next.id == id && next.revision >= (current?.revision ?: 0L) -> snapshot = result
                            else -> error("unexpected agent group snapshot")
                        }
                        offline = false
                    }
                } catch (e: CancellationException) { throw e }
                catch (e: RpcRemoteException) {
                    ensureActive()
                    if (requested.isNotEmpty() && requested == id && !busy && !editing &&
                        e.codeName == ErrorCode.ERROR_CODE_NOT_FOUND.name) {
                        snapshot?.group?.takeIf { it.id == requested }?.let { avatars.forget(it.id, it.members) }
                        failed = false
                        offline = false
                        id = ""
                        return@repeatOnLifecycle
                    }
                    offline = true
                }
                catch (_: Exception) { offline = true }
                delay(if (snapshot?.group?.run_id.isNullOrEmpty() || offline) 3500L else 1000L)
            }
        }
    }
    fun mutate(command: AgentGroupRequest, success: () -> Unit = {}) {
        if (busy) return
        busy = true
        failed = false
        scope.launch {
            try {
                val sending = command.action == "send"
                val prepared = if (sending) command.copy(
                    allow_listeners = !command.brief,
                    attachment_ids = if (media != null && media.draftKeys.isNotEmpty()) draft.upload(media)
                        else command.attachment_ids,
                ) else command
                ensureActive()
                val response = try {
                    channel(prepared)
                } catch (e: RpcRemoteException) {
                    // Bridge 重启后暂存可能提前失效。版本冲突和断线时仍保留已上传的回执。
                    if (prepared.attachment_ids.isNotEmpty() && e.codeName == ErrorCode.ERROR_CODE_INVALID_ARGUMENT.name) {
                        media?.invalidateReceipts()
                    }
                    throw e
                }
                ensureActive()
                if (command.action == "delete") {
                    room?.let { avatars.forget(it.id, it.members) }
                    id = ""
                } else {
                    val next = checkNotNull(response.group)
                    if (command.action == "edit" && room != null) {
                        avatars.forget(room.id, room.members - next.members.toSet())
                    }
                    if (id == next.id) snapshot = response else id = next.id
                }
                editing = false
                offline = false
                if (sending) media?.clear()
                success()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { busy = false }
        }
    }
    // 群聊与主会话一样铺满窗口。禁止系统先平移对话框，再由 Compose 为键盘让位。
    Dialog(::back, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        val light = MaterialTheme.colorScheme.background.luminance() > .5f
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = light
                    isAppearanceLightNavigationBars = light
                }
            }
        }
        val focus = LocalFocusManager.current
        fun openTeam(entry: TeamEntry) {
            focus.clearFocus()
            team = entry
        }
        fun openEditor(tool: String? = null, invite: Boolean = false, roles: Boolean = false) {
            editingRoles = roles
            initialTool = tool
            directInvite = invite
            focus.clearFocus()
            failed = false
            editing = true
        }
        // 保留群聊的滚动位置、输入草稿和头像编辑器。弹层打开时只暴露弹层的操作。
        val backdrop = if (editing) Modifier.clearAndSetSemantics {} else Modifier
        Surface(modifier = backdrop.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            // 键盘与导航栏占据的是同一侧，整个页面只消费一次安全区域。
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                TopAppBar(
                    expandedHeight = layout.headerHeight,
                    windowInsets = WindowInsets(0),
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = {
                        val canManage = !editing && !busy && room != null && room.run_id.isEmpty()
                        val alert = compactions.any { it.alert }
                        val manage = Modifier.clickable(enabled = canManage, onClickLabel = tr(R.string.group_edit)) {
                            GroupHaptics.tick(view)
                            openEditor()
                        }
                        // 提醒可点时将两个入口分开，避免副标题的触摸范围覆盖群名。
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .then(if (alert) Modifier else manage)
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        ) {
                            Text(
                                room?.name ?: tr(R.string.group_title),
                                modifier = if (alert) manage else Modifier,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (room != null) {
                                Text(
                                    if (alert) tr(R.string.team_compaction_alert) else tr(R.string.group_member_group_count, room.members.size),
                                    modifier = if (alert) Modifier.clickable(enabled = !busy, onClickLabel = tr(R.string.team_log)) {
                                        openTeam(TeamEntry.COMPACTION)
                                    } else Modifier,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (alert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton({
                            GroupHaptics.tick(view)
                            back()
                        }, enabled = !busy) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr(R.string.group_back))
                        }
                    },
                    actions = {
                        val iconTint = MaterialTheme.colorScheme.onSurfaceVariant
                        val disabledTint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        if (!editing && room != null) {
                            IconButton({
                                GroupHaptics.tick(view)
                                openEditor(roles = true)
                            }, enabled = !busy) {
                                Icon(
                                    Icons.Outlined.Badge,
                                    tr(R.string.group_roles),
                                    Modifier.size(22.dp),
                                    tint = if (!busy) iconTint else disabledTint,
                                )
                            }
                        }
                        if (!editing && snapshot != null) {
                            if (room == null) {
                                if (!snapshot?.groups.isNullOrEmpty()) {
                                    FilledTonalButton(
                                        onClick = {
                                            GroupHaptics.click(view)
                                            openEditor()
                                        },
                                        enabled = !busy,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.padding(end = 12.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp),
                                    ) {
                                        Icon(Icons.Rounded.Add, tr(R.string.group_new), Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(tr(R.string.group_new_short))
                                    }
                                }
                            } else {
                                IconButton({ openTeam(TeamEntry.CALENDAR) }, enabled = !busy) {
                                    BadgedBox(badge = {
                                        if (room.board?.records?.any { it.state == "pending" } == true) Badge()
                                    }) { Icon(Icons.AutoMirrored.Rounded.EventNote, tr(R.string.team_board), tint = iconTint) }
                                }
                                val canEdit = !busy && room.run_id.isEmpty()
                                IconButton({
                                    GroupHaptics.tick(view)
                                    openEditor(invite = true)
                                }, enabled = canEdit) {
                                    Icon(
                                        Icons.Outlined.PersonAdd,
                                        tr(R.string.group_invite_existing),
                                        Modifier.size(22.dp),
                                        tint = if (canEdit) iconTint else disabledTint,
                                    )
                                }
                                IconButton({
                                    GroupHaptics.tick(view)
                                    openEditor()
                                }, enabled = canEdit) {
                                    Icon(
                                        Icons.Rounded.Tune,
                                        tr(R.string.group_edit),
                                        Modifier.size(22.dp),
                                        tint = if (canEdit) iconTint else disabledTint,
                                    )
                                }
                            }
                        }
                    },
                )
                HorizontalDivider(thickness = .5.dp, color = layout.hairline)
                if (!editing && (offline || failed)) {
                    val colors = MaterialTheme.colorScheme
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = colors.errorContainer,
                        border = BorderStroke(0.5.dp, colors.error.copy(alpha = 0.25f)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = if (failed && !offline) 4.dp else 12.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(16.dp), tint = colors.error)
                            Text(
                                tr(if (failed) R.string.group_failed else R.string.group_offline),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onErrorContainer,
                            )
                            if (failed && !offline) {
                                IconButton(onClick = { failed = false }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Rounded.Close, tr(R.string.group_dismiss), Modifier.size(16.dp), tint = colors.onErrorContainer)
                                }
                            }
                        }
                    }
                }
                when {
                    snapshot == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    room == null -> LazyColumn(Modifier.fillMaxSize()) {
                        if (snapshot?.groups.isNullOrEmpty()) item {
                            Column(
                                Modifier.fillParentMaxSize().padding(24.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Surface(
                                    modifier = Modifier.size(52.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(0.75.dp, layout.hairline),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.Forum,
                                            null,
                                            Modifier.size(24.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                Text(tr(R.string.group_empty), style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(18.dp))
                                FilledTonalButton(
                                    onClick = {
                                        GroupHaptics.click(view)
                                        openEditor()
                                    },
                                    enabled = !busy,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                                ) {
                                    Icon(Icons.Rounded.Add, tr(R.string.group_new), Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(tr(R.string.group_new))
                                }
                            }
                        }
                        val groups = snapshot?.groups.orEmpty().sortedByDescending { it.updated_unix_ms }
                        itemsIndexed(groups, key = { _, group -> group.id }) { index, group ->
                            GroupRow(group, avatars, snapshot?.sessions.orEmpty(), layout) { failed = false; id = group.id }
                            val inset = if (index == groups.lastIndex) 0.dp else layout.textStart
                            HorizontalDivider(Modifier.padding(start = inset), thickness = .5.dp, color = layout.hairline)
                        }
                    }
                    else -> key(room.id) {
                        GroupChat(room, busy, avatars, messages, action, rows, media, draft, reading, checkNotNull(snapshot),
                            offline = offline,
                            searchFiles = searchFiles,
                            resolve = { tool ->
                                // 每次点击都取完整绑定。普通增量轮询可能不带 group，旧绑定不能作为回退。
                                val latest = channel(AgentGroupRequest(action = "get", group_id = room.id))
                                val current = latest.group
                                if (current?.id == room.id && current.revision >= (snapshot?.group?.revision ?: room.revision) &&
                                    tool in current.members && !editing && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                                ) current.profiles.singleOrNull { it.tool == tool }?.sessionIn(latest.sessions)
                                else null
                            },
                            openSession = openLatest, configure = { openEditor(it, roles = room.run_id.isNotBlank()) },
                            send = ::mutate)
                    }
                }
            }
        }

        if (team != null && room != null) TeamPanel(room, avatars, compactions, team == TeamEntry.COMPACTION, busy, failed || offline, {
            if (!busy) { team = null; failed = false }
        }, ::mutate)
        if (editing && editingRoles && room != null) {
            GroupRoles(room, initialTool, avatars, busy, failed, dismiss = ::back) { mutate(it) }
        } else if (editing && directInvite && room != null) {
            val current = checkNotNull(snapshot)
            GroupInvites(
                sessions = current.sessions.filter { it.tool in current.available },
                members = room.members, profiles = room.profiles, avatars = avatars,
                busy = busy, failed = failed, dismiss = ::back,
            ) { members, profiles ->
                if (members == room.members && profiles.toSet() == room.profiles.toSet()) back()
                else mutate(AgentGroupRequest(action = "edit", group_id = room.id, revision = room.revision,
                    name = room.name, members = members, profiles = profiles))
            }
        } else if (editing) GroupEditor(
            room, checkNotNull(snapshot), initialTool, openSession, avatars, busy, failed, offline,
            dismiss = ::back, commit = ::mutate,
        )
    }
}

@Composable
internal fun GroupPortraits(avatars: GroupFaces, room: AgentGroup) {
    Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
        room.members.forEach { member ->
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.background),
            ) {
                Box(Modifier.padding(2.dp), contentAlignment = Alignment.Center) {
                    avatars.Portrait(room, member, 30.dp)
                }
            }
        }
    }
}
