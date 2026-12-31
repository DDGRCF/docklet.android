package dev.ddgrcf.docklet.groups

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.proto.v1.AgentGroup
import dev.ddgrcf.docklet.proto.v1.AgentGroupPost
import dev.ddgrcf.docklet.proto.v1.AgentGroupRequest
import dev.ddgrcf.docklet.proto.v1.AgentGroupResponse
import dev.ddgrcf.docklet.proto.v1.AgentGroupSession
import kotlinx.coroutines.launch

// 与普通会话一样，超长的末条消息也由 LazyColumn 将偏移钳制到实际底部。
private const val GROUP_END_OFFSET = 1_000_000

// 与草稿一起保存在工作站的导航条目中。Dialog 关闭时，内部列表的布局信息已经可能为空。
internal class GroupReading(var seq: Long = 0L, var offset: Int = 0, var tail: Long = 0L) {
    companion object {
        fun saver(bridge: String, id: String) = listSaver<GroupReading, Any>(
            save = { listOf(bridge, id, it.seq, it.offset, it.tail) },
            restore = {
                if (it[0] == bridge && it[1] == id) GroupReading(it[2] as Long, it[3] as Int, it[4] as Long)
                else null
            },
        )
    }

    fun track(list: LazyListState, latest: Long) {
        val index = list.firstVisibleItemIndex
        val first = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return
        seq = if (list.canScrollForward) first.key as? Long ?: 0L else 0L
        offset = list.firstVisibleItemScrollOffset
        tail = latest
    }
}

@Composable
private fun Modifier.dismissGroupInputOnGesture(list: LazyListState, onDismiss: () -> Unit = {}): Modifier {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val currentDismiss by rememberUpdatedState(onDismiss)
    fun dismiss() {
        focus.clearFocus(force = true)
        keyboard?.hide()
        currentDismiss()
    }
    // 只响应列表自身的手势，自动跟随、跳到 @ 和键盘调整视口都不能打断输入。
    LaunchedEffect(list, focus, keyboard) {
        list.interactionSource.interactions.collect { if (it is DragInteraction.Start) dismiss() }
    }
    return pointerInput(focus, keyboard) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = true, pass = PointerEventPass.Main)
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                val change = event.changes.singleOrNull()?.takeIf { it.id == down.id } ?: break
                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                if (!change.pressed) {
                    if (!change.isConsumed && change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) {
                        dismiss()
                    }
                    break
                }
            }
        }
    }
}

@Composable
internal fun ColumnScope.GroupChat(
    room: AgentGroup,
    busy: Boolean,
    avatars: GroupAvatars,
    messages: GroupMessages,
    action: GroupAction,
    rows: GroupComposerRows,
    media: GroupAttachments?,
    draft: GroupDraft,
    reading: GroupReading,
    snapshot: AgentGroupResponse,
    offline: Boolean,
    searchFiles: (suspend (cwd: String, query: String) -> List<GroupFileSuggestion>)? = null,
    resolve: suspend (String) -> AgentGroupSession?,
    openSession: (AgentGroupSession) -> Unit,
    configure: (String) -> Unit,
    send: (AgentGroupRequest, () -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val active = remember(room) {
        room.activeMembers()
    }
    val portraits = remember(room, active) { room.livePortraits(active) }
    val listeners = room.members.filter { it !in active && it !in portraits }
    val question = room.posts.lastOrNull { it.kind == "question" }
    val latestQuestion = question?.seq
    var lastExpiry by remember(room.id) { mutableLongStateOf(0L) }
    val work = remember(room, lastExpiry) {
        room.workSummary(question, latest = true, now = maxOf(lastExpiry, System.currentTimeMillis()))
    }
    // 仅在展示中的团队任务到期时重算一次。离线或群快照未变化时也不会一直显示过期待办。
    work?.expiresAt?.let { deadline ->
        LaunchedEffect(room.id, deadline) {
            delay(deadline - System.currentTimeMillis())
            lastExpiry = deadline
        }
    }
    var viewing by rememberSaveable(room.id) { mutableStateOf<Long?>(null) }
    val links = room.profiles.mapNotNull { profile ->
        profile.sessionIn(snapshot.sessions)?.let { profile.tool to it }
    }.toMap()
    // 等待用户操作的成员保留独立入口，其余活跃成员共用一个列表项。
    val (waiting, responding) = room.members.filter { it in active }.partition {
        val state = links[it]?.state
        state == "approval" || state == "input"
    }
    val progressItems = waiting.size + if (responding.isEmpty()) 0 else 1
    val totalItems = maxOf(1, room.posts.size) + progressItems
    val anchor = remember(reading) { room.posts.indexOfFirst { reading.seq > 0 && it.seq == reading.seq } }
    val list = remember(reading) {
        if (anchor >= 0) LazyListState(anchor, reading.offset) else LazyListState(totalItems - 1, GROUP_END_OFFSET)
    }
    var followBottom by remember(list) { mutableStateOf(anchor < 0) }
    var unseen by rememberSaveable(room.id) { mutableStateOf(false) }
    var progressExpanded by rememberSaveable(room.id, room.run_id, responding.size == 1) { mutableStateOf(false) }
    LaunchedEffect(responding.size) {
        if (responding.size <= 1) progressExpanded = false
    }
    var mentionTarget by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var mentionSeq by remember { mutableLongStateOf(0L) }
    val tailKey = (room.posts.lastOrNull()?.seq ?: 0L) to progressItems
    var previousTail by remember(list) { mutableLongStateOf(if (anchor >= 0) reading.tail else tailKey.first) }

    LaunchedEffect(list, tailKey.first) {
        snapshotFlow { list.layoutInfo }.collect { reading.track(list, tailKey.first) }
    }

    LaunchedEffect(tailKey) {
        val newPost = tailKey.first > previousTail
        previousTail = tailKey.first
        if (followBottom) {
            unseen = false
            list.scrollToItem(totalItems - 1, GROUP_END_OFFSET)
        } else if (newPost) {
            unseen = true
        }
    }
    // 键盘和 @ 选人会缩小视口。仅在原来贴着底部时跟随，保留翻阅历史的位置。
    LaunchedEffect(list) {
        var height = 0
        snapshotFlow { list.layoutInfo.viewportSize.height to list.canScrollForward }.collect { (next, canForward) ->
            if (next <= 0) return@collect
            if (followBottom && next in 1 until height && !list.isScrollInProgress) {
                list.scrollBy((height - next).toFloat())
            }
            height = next
            followBottom = !canForward
            if (!canForward) unseen = false
        }
    }

    val settings = configure.takeUnless { busy }
    val notice = remember { SnackbarHostState() }
    val unavailable = tr(R.string.group_no_session)
    val latestRoom by rememberUpdatedState(room)
    val latestOpen by rememberUpdatedState(openSession)
    val latestResolve by rememberUpdatedState(resolve)
    var locating by remember { mutableStateOf(false) }
    var highlight by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(highlight) {
        if (highlight != null) {
            delay(1250)
            highlight = null
        }
    }
    // 一次只解析一个目标。会话离线或未绑定时只在本群定位，绝不猜测同工具的其他会话。
    val jump: (String) -> Unit = remember(scope, unavailable) {
        { tool ->
            if (!locating && tool in latestRoom.members) {
                locating = true
                scope.launch {
                    try {
                        val target = try {
                            latestResolve(tool)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            null
                        }
                        ensureActive()
                        if (tool !in latestRoom.members) return@launch
                        if (target != null) {
                            reading.track(list, latestRoom.posts.lastOrNull()?.seq ?: 0L)
                            latestOpen(target)
                        } else {
                            val index = latestRoom.posts.indexOfLast { it.author == tool && it.kind != "error" }
                            if (index >= 0) {
                                list.animateScrollToItem(index)
                                highlight = latestRoom.posts.getOrNull(index)?.takeIf { it.author == tool }?.seq
                            } else {
                                scope.launch { notice.currentSnackbarData?.dismiss(); notice.showSnackbar(unavailable) }
                            }
                        }
                    } finally {
                        locating = false
                    }
                }
            }
        }
    }
    val names = room.members.associateWith { room.memberName(avatars, it) }
    val primary = MaterialTheme.colorScheme.primary
    val mentions = remember(names, primary, jump) { GroupMentions(uniqueMentionNames(names), names, primary, jump) }
    // 同一轮的回复共用提问时的显示名。之后有成员改名，旧链接依旧指向原来的成员。
    val topics = remember(room.posts, names, primary, jump) {
        room.posts.filter { it.kind == "question" && it.display_names.isNotEmpty() }.associate { question ->
            val roster = question.display_names.associate { it.tool to it.name }
            question.seq to GroupMentions(uniqueMentionNames(roster), roster.filterKeys { it in names }, primary, jump)
        }
    }
    val farFromBottom by remember(list) {
        derivedStateOf {
            if (!list.canScrollForward) return@derivedStateOf false
            val info = list.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull() ?: return@derivedStateOf false
            val itemsRemaining = info.totalItemsCount - 1 - lastVisible.index
            val overflowPx = lastVisible.offset + lastVisible.size - info.viewportEndOffset
            itemsRemaining >= 2 || overflowPx > info.viewportSize.height / 2
        }
    }
    val showBottomJump = unseen || (!followBottom && farFromBottom)
    val rowGap = if (responding.isEmpty()) 22.dp else 8.dp
    // 查看进度只用当前快照。新问题到来时，已打开的面板仍指向原问题。
    val focus = LocalFocusManager.current
    fun openWork(topic: Long) {
        focus.clearFocus()
        viewing = topic
    }
    fun historicNames(post: AgentGroupPost) =
        names + post.display_names.associate { it.tool to it.name }
    work?.let { WorkButton(it, names, historical = false) { openWork(it.topic) } }
    viewing?.let { topic ->
        val current = topic == (latestQuestion ?: 0L)
        val origin = room.posts.firstOrNull { it.seq == topic && it.kind == "question" }
        val data = if (current) work else origin?.let { room.workSummary(it, latest = false) }
        if (data == null) {
            LaunchedEffect(topic) { viewing = null }
        } else {
            GroupWorkPanel(data, if (current || origin == null) names else historicNames(origin),
                if (!current || offline) emptyMap() else links.filterKeys { it in active }.mapValues { it.value.state },
                offline, dismiss = { viewing = null }) { seq ->
                viewing = null
                scope.launch {
                    val index = latestRoom.posts.indexOfFirst { it.seq == seq && it.topic_seq == topic }
                    if (index >= 0) {
                        followBottom = false
                        list.scrollToItem(index)
                        highlight = seq
                    }
                }
            }
        }
    }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(
            Modifier.fillMaxSize().dismissGroupInputOnGesture(list, onDismiss = { progressExpanded = false }), state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp,
                bottom = if (responding.isNotEmpty() && waiting.isEmpty()) 6.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(rowGap),
        ) {
            if (room.posts.isEmpty()) item(key = "empty") {
                Column(Modifier.fillMaxWidth().padding(vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        room.members.forEach { name ->
                            avatars.Portrait(room, name, 64.dp, edit = true, slot = GroupPortraitSlot.MESSAGE)
                        }
                    }
                    Text(room.members.joinToString(" · ") { room.memberName(avatars, it) },
                        style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    Text(tr(R.string.group_start), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
            items(room.posts, key = { it.seq }) { post ->
                val tint by animateColorAsState(
                    if (highlight == post.seq) primary.copy(alpha = .09f) else Color.Transparent,
                    label = "mentionTarget",
                )
                // 消息之间仍留 22dp，末条消息和进度之间只留 8dp，另有透明的点击留白。
                val gap = if (post.seq == room.posts.last().seq) 0.dp else 22.dp - rowGap
                Column(Modifier.fillMaxWidth().padding(bottom = gap).drawBehind {
                    if (tint.alpha > 0f) {
                        val hx = 8.dp.toPx()
                        val vy = 6.dp.toPx()
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(-hx, -vy),
                            size = Size(size.width + hx * 2, size.height + vy * 2),
                            cornerRadius = CornerRadius(12.dp.toPx()),
                        )
                    }
                }) {
                    // 迟到的答复仍属于原问题。仅在它与补充交错时标记来源。
                    if (post.kind != "question" && post.topic_seq > 0L &&
                        room.posts.any { it.continues_topic > 0L && it.seq in (post.topic_seq + 1) until post.seq }) {
                        Text(tr(R.string.group_before_interjection), Modifier.padding(start = 30.dp, bottom = 4.dp),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    GroupMessage(
                        room, post, avatars, portraits[post.author] == post.seq, media, messages,
                        topics[if (post.kind == "question") post.seq else post.topic_seq] ?: mentions,
                        linked = links[post.author] != null, selected = post.author in draft.speakers.value,
                        configure = settings, jump = jump,
                        onMention = { tool -> mentionTarget = ++mentionSeq to tool },
                    )
                    if (post.kind == "question" && post.seq != latestQuestion && post.work.isNotEmpty()) {
                        room.workSummary(post, latest = false)?.let {
                            WorkButton(it, historicNames(post), historical = true) { openWork(post.seq) }
                        }
                    }
                    // 还没有发言的旁听伙伴没有回复头像，先在最新问题下方显示。
                    if (post.seq == latestQuestion && active.isEmpty() && listeners.isNotEmpty()) {
                        avatars.ListeningPortraits(room, post.seq, listeners)
                    }
                    if (room.stage == "idle" && room.run_id.isEmpty() && post.kind == "question" &&
                        room.posts.lastOrNull()?.seq == post.seq) {
                        Text(tr(R.string.group_no_replies), Modifier.align(Alignment.End).padding(top = 6.dp),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (responding.isNotEmpty()) item(key = "group_progress") {
                GroupReplyProgress(
                    room = room,
                    members = responding,
                    avatars = avatars,
                    expanded = progressExpanded,
                    onExpandedChange = { progressExpanded = it },
                    jump = jump,
                    modifier = Modifier.animateItem(fadeInSpec = tween(190), placementSpec = tween(230), fadeOutSpec = tween(110)),
                )
            }
            items(waiting, key = { "waiting_$it" }) { tool ->
                WaitingMemberRow(room, tool, avatars, links.getValue(tool).state, jump,
                    Modifier.animateItem(fadeInSpec = tween(190), placementSpec = tween(230), fadeOutSpec = tween(110)))
            }
        }
        if (locating) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp).align(Alignment.TopCenter),
            )
        }
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SnackbarHost(notice)
            AnimatedVisibility(
                visible = showBottomJump,
                enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.85f, animationSpec = tween(180)),
                exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.85f, animationSpec = tween(160)),
            ) {
                GroupScrollToBottomButton(
                    highlighted = unseen || active.isNotEmpty(),
                    hasUnread = unseen,
                    onClick = {
                        scope.launch {
                            unseen = false
                            followBottom = true
                            messages.scrollToEnd(list, totalItems - 1)
                        }
                    },
                )
            }
        }
    }
    if (room.stage == "updating" || room.profiles.any { it.session_id.isNotBlank() }) {
        val hint = when {
            room.stage == "updating" -> R.string.group_updating
            room.stage == "stopped" -> R.string.group_member_linked_stop
            else -> null
        }
        if (hint != null) Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Text(tr(hint), Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    GroupComposer(room, busy, avatars, action, rows, media, draft,
        sessions = snapshot.sessions,
        searchFiles = searchFiles,
        mentionTarget = mentionTarget,
        onFocus = { progressExpanded = false }, send = send)
    avatars.MemberEditor(room, active, links.mapValues { it.value.state })
}

@Composable
private fun GroupMessage(
    room: AgentGroup, post: AgentGroupPost, avatars: GroupAvatars, livePortrait: Boolean,
    media: GroupAttachments?, messages: GroupMessages, mentions: GroupMentions,
    linked: Boolean, selected: Boolean, configure: ((String) -> Unit)?, jump: (String) -> Unit,
    onMention: (String) -> Unit,
) {
    if (post.author == "system" || post.author == "schedule") {
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
            Text(post.text, Modifier.padding(14.dp))
        }
        return
    }
    if (post.kind == "question") {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            post.attachments.forEach { part ->
                key(part.media_id) { if (media != null) media.Message(part) else Text(part.filename) }
            }
            val body = remember(post, mentions) { mentions.format(post.text, post.mentions) }
            if (body.isNotBlank()) messages.Question(body)
        }
        return
    }
    val tool = post.author
    val present = tool in room.members
    val name = mentions.name(tool) ?: room.memberName(avatars, tool)
    val enter = tr(R.string.group_member_enter)
    val settings = tr(if (room.run_id.isBlank()) R.string.group_member_settings else R.string.group_role_for, name)
    val label = when {
        !present -> Modifier
        linked -> Modifier.semantics { contentDescription = enter }.combinedClickable(
            onClickLabel = enter, onClick = { jump(tool) },
            onLongClickLabel = settings, onLongClick = configure?.let { edit -> { edit(tool) } },
        )
        configure != null -> Modifier.clickable(onClickLabel = settings) { configure(tool) }
        else -> Modifier
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        messages.Author(name, label) { avatars.ReplyPortrait(room, tool, livePortrait) }
        if (post.kind == "error") {
            val colors = MaterialTheme.colorScheme
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.errorContainer.copy(alpha = 0.65f),
                border = BorderStroke(0.5.dp, colors.error.copy(alpha = 0.25f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(16.dp), tint = colors.error)
                    Text(memberError(post.text), style = MaterialTheme.typography.bodySmall, color = colors.onErrorContainer)
                }
            }
        } else if (post.text.isNotBlank()) {
            messages.Body(post.text, remember(mentions) { mentions::body })
            messages.Actions(post.text, name, selected, if (present) ({ onMention(tool) }) else null)
        }
    }
}

@Composable
private fun WaitingMemberRow(
    room: AgentGroup, tool: String, avatars: GroupAvatars, state: String, jump: (String) -> Unit, modifier: Modifier,
) {
    val label = tr(R.string.group_member_enter)
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    Surface(
        onClick = {
            GroupHaptics.click(view)
            jump(tool)
        },
        modifier = modifier.fillMaxWidth().semantics { contentDescription = label },
        shape = RoundedCornerShape(14.dp),
        color = colors.tertiaryContainer.copy(alpha = 0.42f),
        border = BorderStroke(0.5.dp, colors.tertiary.copy(alpha = 0.35f)),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            avatars.ReplyPortrait(room, tool, live = true, state = state, editable = false)
            Text(
                room.memberName(avatars, tool), modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.titleSmall, color = colors.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Crossfade(state, animationSpec = tween(180), label = "waitingStatus", modifier = Modifier.weight(1f)) { current ->
                val tint = colors.tertiary
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(if (current == "approval") Icons.Rounded.VerifiedUser else Icons.AutoMirrored.Rounded.Reply,
                        contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
                    Text(sessionState(current), style = MaterialTheme.typography.labelMedium, color = tint,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.tertiary, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun GroupScrollToBottomButton(
    highlighted: Boolean,
    hasUnread: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var hapticFiredOnPress by remember { mutableStateOf(false) }

    LaunchedEffect(pressed) {
        if (pressed) {
            GroupHaptics.click(view)
            hapticFiredOnPress = true
        }
    }

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "group_scroll_to_bottom_scale",
    )
    val arrowOffsetY by animateDpAsState(
        targetValue = if (pressed) 2.dp else 0.dp,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "group_scroll_to_bottom_arrow_offset",
    )
    val elevation by animateDpAsState(
        targetValue = if (pressed) 0.dp else 2.dp,
        animationSpec = tween(durationMillis = 90),
        label = "group_scroll_to_bottom_elevation",
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            pressed && highlighted -> colors.primary
            pressed || highlighted -> colors.primaryContainer
            else -> colors.surface
        },
        animationSpec = tween(durationMillis = 90),
        label = "group_scroll_to_bottom_container",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            pressed && highlighted -> colors.onPrimary
            pressed || highlighted -> colors.primary
            else -> colors.onSurface
        },
        animationSpec = tween(durationMillis = 90),
        label = "group_scroll_to_bottom_content",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            pressed -> colors.primary
            highlighted -> colors.primary.copy(alpha = 0.35f)
            else -> colors.outlineVariant
        },
        animationSpec = tween(durationMillis = 90),
        label = "group_scroll_to_bottom_border",
    )
    val label = tr(if (hasUnread) R.string.group_new_messages else R.string.group_back_to_bottom)

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = label,
                onClick = {
                    if (!hapticFiredOnPress) {
                        GroupHaptics.click(view)
                    }
                    hapticFiredOnPress = false
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                },
        ) {
            Surface(
                shape = CircleShape,
                color = containerColor,
                contentColor = contentColor,
                shadowElevation = elevation,
                border = BorderStroke(
                    width = if (pressed) 1.25.dp else if (highlighted) 0.75.dp else 0.5.dp,
                    color = borderColor,
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .indication(interactionSource, ripple(bounded = true)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDownward,
                        contentDescription = label,
                        modifier = Modifier
                            .size(20.dp)
                            .offset(y = arrowOffsetY),
                    )
                }
            }
            if (hasUnread) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-1).dp, y = 1.dp)
                        .size(9.dp)
                        .background(colors.primary, CircleShape)
                        .border(1.5.dp, colors.background, CircleShape),
                )
            }
        }
    }
}
