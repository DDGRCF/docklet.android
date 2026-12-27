package dev.ddgrcf.sidekick.groups

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.proto.v1.AgentGroupPost
import dev.ddgrcf.sidekick.proto.v1.AgentGroupRequest
import dev.ddgrcf.sidekick.proto.v1.AgentGroupResponse
import dev.ddgrcf.sidekick.proto.v1.AgentGroupSession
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
private fun Modifier.dismissGroupInputOnGesture(list: LazyListState): Modifier {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun dismiss() {
        focus.clearFocus(force = true)
        keyboard?.hide()
    }
    // 只响应列表自身的手势，自动跟随、跳到 @ 和键盘调整视口都不能打断输入。
    LaunchedEffect(list, focus, keyboard) {
        list.interactionSource.interactions.collect { if (it is DragInteraction.Start) dismiss() }
    }
    return pointerInput(focus, keyboard) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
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
    val latestQuestion = room.posts.lastOrNull { it.kind == "question" }?.seq
    val typingList = remember(room.members, active) { room.members.filter { it in active } }
    val totalItems = maxOf(1, room.posts.size) + typingList.size
    val anchor = remember(reading) { room.posts.indexOfFirst { reading.seq > 0 && it.seq == reading.seq } }
    val list = remember(reading) {
        if (anchor >= 0) LazyListState(anchor, reading.offset) else LazyListState(totalItems - 1, GROUP_END_OFFSET)
    }
    var followBottom by remember(list) { mutableStateOf(anchor < 0) }
    var unseen by rememberSaveable(room.id) { mutableStateOf(false) }
    var mentionTarget by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var mentionSeq by remember { mutableLongStateOf(0L) }
    val tailKey = (room.posts.lastOrNull()?.seq ?: 0L) to typingList.size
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

    val settings = configure.takeIf {
        snapshot.profiles_supported && (room.run_id.isBlank() || snapshot.role_changes_supported) && !busy
    }
    val links = room.profiles.mapNotNull { profile ->
        profile.sessionIn(snapshot.sessions)?.let { profile.tool to it }
    }.toMap()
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
    Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(
            Modifier.fillMaxSize().dismissGroupInputOnGesture(list), state = list,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            if (room.posts.isEmpty()) item(key = "empty") {
                Column(Modifier.fillMaxWidth().padding(vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        room.members.forEach { name ->
                            avatars.Portrait(room, name, 64.dp, edit = true, slot = GroupPortraitSlot.MESSAGE)
                        }
                    }
                    Text(room.members.joinToString(" · ") { room.memberName(avatars, it) }, style = MaterialTheme.typography.titleMedium)
                    Text(tr(R.string.group_start), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(room.posts, key = { it.seq }) { post ->
                val tint by androidx.compose.animation.animateColorAsState(
                    if (highlight == post.seq) primary.copy(alpha = .09f) else androidx.compose.ui.graphics.Color.Transparent,
                    label = "mentionTarget",
                )
                Column(Modifier.fillMaxWidth().background(tint, RoundedCornerShape(12.dp))) {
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
                    // 还没有发言的旁听伙伴没有回复头像，先在最新问题下方显示。
                    if (post.seq == latestQuestion && listeners.isNotEmpty()) {
                        avatars.ListeningPortraits(room, post.seq, listeners)
                    }
                    if (room.stage == "idle" && room.run_id.isEmpty() && post.kind == "question" &&
                        room.posts.lastOrNull()?.seq == post.seq && snapshot.listeners_supported) {
                        Text(tr(R.string.group_no_replies), Modifier.align(Alignment.End).padding(top = 6.dp),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            items(typingList, key = { "typing_$it" }) { tool ->
                TypingRow(room, tool, avatars, links[tool], jump,
                    Modifier.animateItem(fadeInSpec = tween(190), placementSpec = tween(230), fadeOutSpec = tween(110)))
            }
        }
        SnackbarHost(notice, Modifier.align(Alignment.BottomCenter))
        androidx.compose.animation.AnimatedVisibility(
            visible = unseen,
            enter = fadeIn(tween(150)) + scaleIn(tween(150), initialScale = 0.9f),
            exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.9f),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
        ) {
            Surface(
                onClick = {
                    scope.launch {
                        unseen = false
                        followBottom = true
                        messages.scrollToEnd(list, totalItems - 1)
                    }
                },
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shadowElevation = 3.dp,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(16.dp))
                    Text(tr(R.string.group_new_messages), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
    if (room.stage == "updating" || room.profiles.any { it.session_id.isNotBlank() }) {
        val hint = when {
            room.stage == "updating" -> R.string.group_updating
            room.stage == "stopped" -> R.string.group_member_linked_stop
            !snapshot.auto_sessions_supported && !media?.draftKeys.isNullOrEmpty() -> R.string.group_member_image_hint
            else -> null
        }
        if (hint != null) Text(tr(hint), Modifier.padding(horizontal = 20.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    GroupComposer(room, busy, avatars, action, rows, media, draft,
        snapshot.listeners_supported, snapshot.interjections_supported, mentionTarget, send)
    avatars.MemberEditor(room, active, links.mapValues { it.value.state })
}

@Composable
private fun GroupMessage(
    room: AgentGroup, post: AgentGroupPost, avatars: GroupAvatars, livePortrait: Boolean,
    media: GroupAttachments?, messages: GroupMessages, mentions: GroupMentions,
    linked: Boolean, selected: Boolean, configure: ((String) -> Unit)?, jump: (String) -> Unit,
    onMention: (String) -> Unit,
) {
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
    val name = room.memberName(avatars, tool)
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
            Text(memberError(post.text), color = MaterialTheme.colorScheme.error)
        } else if (post.text.isNotBlank()) {
            messages.Body(post.text, remember(mentions) { mentions::body })
            messages.Actions(post.text, name, selected, if (present) ({ onMention(tool) }) else null)
        }
    }
}

@Composable
private fun TypingRow(
    room: AgentGroup, tool: String, avatars: GroupAvatars,
    session: AgentGroupSession?, jump: (String) -> Unit, modifier: Modifier,
) {
    val label = tr(R.string.group_member_enter)
    val action = if (session == null) Modifier else Modifier.clickable(onClickLabel = label) { jump(tool) }
    val state = when (session?.state) {
        "approval", "input", "working" -> session.state
        else -> if (room.stage == "review") "review" else "thinking"
    }
    val needsUser = state == "approval" || state == "input"
    Row(
        modifier.fillMaxWidth().then(action).padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        avatars.ReplyPortrait(room, tool, live = true, state = if (needsUser) state else "working")
        Text(
            room.memberName(avatars, tool), modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        // 仅切换状态区域，头像和名字保持原位。等待用户时不继续播放回复动画。
        Crossfade(state, animationSpec = tween(180), label = "replyStatus") { current ->
            val waiting = current == "approval" || current == "input"
            val tint = if (waiting) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                    if (waiting) {
                        Icon(if (current == "approval") Icons.Rounded.VerifiedUser else Icons.AutoMirrored.Rounded.Reply,
                            contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
                    } else {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp).testTag("group_reply_progress_$tool"),
                            strokeWidth = 1.6.dp, color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Text(
                    when (current) {
                        "review" -> tr(R.string.group_reviewing)
                        "thinking" -> tr(R.string.group_thinking)
                        else -> sessionState(current)
                    },
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodySmall, color = tint,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
