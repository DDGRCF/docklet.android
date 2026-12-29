package dev.ddgrcf.docklet.groups

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ddgrcf.docklet.proto.v1.AgentGroup
import dev.ddgrcf.docklet.proto.v1.AgentGroupRequest
import dev.ddgrcf.docklet.proto.v1.AgentGroupSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import java.util.UUID

/** 主应用提供同一套圆形发送和停止控件，群聊只决定当前动作。 */
typealias GroupAction = @Composable (
    running: Boolean, ready: Boolean, onSend: () -> Unit, onStop: () -> Unit,
) -> Unit

/** 群聊只提供内容，收放布局与普通会话使用相同实现。 */
typealias GroupComposerRows = @Composable (
    expanded: Boolean,
    leading: (@Composable () -> Unit)?,
    field: @Composable (Modifier) -> Unit,
    tools: @Composable RowScope.() -> Unit,
    trailing: @Composable () -> Unit,
) -> Unit

/** 按工作站与群隔离草稿，进出成员会话不改变发送对象。 */
internal class GroupDraft {
    val input = mutableStateOf(TextFieldValue())
    val speakers = mutableStateOf(emptySet<String>())
    val references = mutableStateOf(emptyList<String>())
    val discussion = mutableStateOf(true)
    private var uploadJob by mutableStateOf<Job?>(null)
    val uploading get() = uploadJob != null

    // 取消只作用于上传子任务。提交前撤下入口，迟到的点击不能中断提交或停止讨论。
    suspend fun upload(media: GroupAttachments): List<String> = coroutineScope {
        uploadJob = coroutineContext.job
        try {
            val ids = media.upload()
            ensureActive()
            ids
        } finally { uploadJob = null }
    }

    fun cancelUpload() { uploadJob?.cancel() }

    private data class Submission(
        val text: String, val speakers: Set<String>, val discuss: Boolean,
        val files: List<String>, val references: List<String>,
    )
    private var previous: Submission? = null
    private var request = ""

    private fun current(files: List<String>) = Submission(
        input.value.text, speakers.value, discussion.value, files.toList(), references.value.toList(),
    )

    fun requestId(files: List<String>): String {
        val submission = current(files)
        if (previous != submission) {
            previous = submission
            request = UUID.randomUUID().toString()
        }
        return request
    }

    /** 发送回执丢失后，读回同一请求即可确认。保留等待期间新编辑的草稿。 */
    fun acknowledge(room: AgentGroup, media: GroupAttachments?): Boolean {
        val submitted = previous ?: return false
        if (room.posts.none { it.kind == "question" && it.request_id == request }) return false
        if (submitted == current(media?.draftKeys.orEmpty())) {
            media?.clear()
            sent()
        } else {
            media?.invalidateReceipts()
            previous = null
        }
        return true
    }

    companion object {
        // Navigation 3 切换至成员原会话时会释放群页面。仅恢复同一工作站同一群的编辑状态，
        // 不保存上传任务、焦点、键盘或原件。回执未到时保留当前提交的请求号，避免回到群里重复发送。
        fun saver(bridge: String, room: String) = listSaver<GroupDraft, Any>(
            save = { draft ->
                val value = draft.input.value
                val submitted = draft.previous
                val unchanged = submitted != null && submitted == draft.current(submitted.files)
                val text = value.text.takeIf { it.length <= 8192 }.orEmpty()
                listOf(bridge, room, text, value.selection.start, value.selection.end,
                    draft.speakers.value.joinToString(","), draft.discussion.value,
                    if (unchanged && text == value.text) draft.request else "", ArrayList(draft.references.value)) +
                    if (unchanged) submitted.files else emptyList()
            },
            restore = { values ->
                if (values[0] != bridge || values[1] != room) null else GroupDraft().apply {
                    val text = values[2] as String
                    input.value = TextFieldValue(text, TextRange(
                        (values[3] as Int).coerceIn(0, text.length), (values[4] as Int).coerceIn(0, text.length)))
                    speakers.value = (values[5] as String).split(',').filter { it.isNotEmpty() }.toSet()
                    discussion.value = values[6] as Boolean
                    request = values[7] as String
                    references.value = (values[8] as List<*>).filterIsInstance<String>()
                    if (request.isNotEmpty()) previous = current(values.drop(9).filterIsInstance<String>())
                }
            },
        )
    }

    fun sent() {
        previous = null
        input.value = TextFieldValue()
        speakers.value = emptySet()
        references.value = emptyList()
    }
}

@Composable
internal fun GroupComposer(
    room: AgentGroup,
    busy: Boolean,
    avatars: GroupAvatars,
    action: GroupAction,
    rows: GroupComposerRows,
    media: GroupAttachments?,
    state: GroupDraft,
    sessions: List<AgentGroupSession> = emptyList(),
    searchFiles: (suspend (cwd: String, query: String) -> List<GroupFileSuggestion>)? = null,
    mentionTarget: Pair<Long, String>? = null,
    onFocus: () -> Unit = {},
    send: (AgentGroupRequest, () -> Unit) -> Unit,
) {
    var draft by state.input
    val text = draft.text
    var selected by state.speakers
    var references by state.references
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val requester = remember { FocusRequester() }
    var discuss by state.discussion
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(mentionTarget?.first) {
        val tool = mentionTarget?.second ?: return@LaunchedEffect
        if (!busy && tool in room.members) {
            selected = selected + tool
            requester.requestFocus()
            keyboard?.show()
        }
    }
    val aliases = room.mentionAliases(avatars)
    val candidates = room.members + aliases.keys
    val fragment = if (focused && draft.selection.collapsed) mentionQuery(text, draft.selection.end, candidates) else null
    val query = fragment?.let { text.substring(it.first + 1, it.last + 1) }
    val extraFragment = if (focused && draft.selection.collapsed) groupMentionFragment(text, draft.selection.end) else null
    val extraQuery = extraFragment?.let { text.substring(it.first + 1, it.last + 1) }
    val linkedSessionIds = remember(room.profiles) {
        room.profiles.mapNotNull { it.session_id.takeIf(String::isNotBlank) }.toSet()
    }
    val groupCwd = remember(room.profiles, sessions) {
        room.profiles.mapNotNull { it.sessionIn(sessions)?.cwd?.takeIf(String::isNotBlank) }.firstOrNull()
            ?: sessions.firstOrNull { it.cwd.isNotBlank() }?.cwd
    }
    val externalSessions = remember(sessions, linkedSessionIds) {
        sessions.filter { it.session_id.isNotBlank() && it.session_id !in linkedSessionIds }
    }
    var fileMatches by remember(room.id) { mutableStateOf<List<GroupFileSuggestion>>(emptyList()) }
    LaunchedEffect(extraQuery, groupCwd, searchFiles) {
        val q = extraQuery
        val cwd = groupCwd
        if (q == null || cwd.isNullOrBlank() || searchFiles == null) {
            fileMatches = emptyList()
            return@LaunchedEffect
        }
        delay(140)
        fileMatches = try {
            searchFiles(cwd, q)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }
    val extraCandidates = remember(extraQuery, fileMatches, externalSessions, references) {
        if (extraQuery == null) emptyList()
        else rankGroupExtraMentions(
            query = extraQuery,
            files = fileMatches,
            externalSessions = if (references.size < 3) externalSessions else emptyList(),
            excludedSessionIds = references.toSet(),
        )
    }
    // 列表暂缺的引用仍可移除，等待它恢复或被移除后再允许提交。
    val available = remember(externalSessions) { externalSessions.associateBy { it.session_id } }
    val referencesReady = references.all { it in available }
    // 全群可见时，没在通讯录里的口头称呼也原样送达。定向发送或成员已离群时仍防止误发。
    val targets = groupTargets(text, selected, room.members, aliases, allowUnknown = discuss)
    val keys = media?.draftKeys.orEmpty()
    val working = room.run_id.isNotBlank()
    val expanded = focused || text.isNotEmpty() || keys.isNotEmpty() || selected.isNotEmpty() || references.isNotEmpty()
    val palette = MaterialTheme.colorScheme
    val border by animateColorAsState(
        if (focused) palette.secondary.copy(alpha = .55f) else palette.outlineVariant,
        tween(160), label = "groupFocus",
    )
    val view = LocalView.current
    val style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 23.sp)
    val trailing: @Composable () -> Unit = {
        if (state.uploading) {
            IconButton(onClick = {
                GroupHaptics.tick(view)
                state.cancelUpload()
            }) {
                Icon(Icons.Rounded.Close, tr(R.string.group_cancel_upload))
            }
        } else if (busy) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
        } else {
            val canSend = referencesReady && (text.isNotBlank() || keys.isNotEmpty()) && media?.selecting != true && text.trim().toByteArray().size <= 8192 && targets != null
            action(working, canSend, {
                if (canSend) {
                    GroupHaptics.click(view)
                    val requestId = state.requestId(keys)
                    val listeners = if (discuss) room.members else targets.orEmpty().ifEmpty { room.members }
                    avatars.submitting(room, listeners, requestId)
                    send(AgentGroupRequest(action = "send", group_id = room.id, text = text.trim(),
                        continue_run_id = room.run_id,
                        display_names = room.displayNames(avatars),
                        mentions = targets.orEmpty(), request_id = requestId, revision = room.revision, brief = !discuss,
                        reference_session_ids = references)) {
                        avatars.sent(room, listeners, text)
                        // 回执到达时焦点可能已交给搜索或弹窗。
                        if (focused) focus.clearFocus()
                        state.sent()
                    }
                }
            }, {
                if (working) {
                    GroupHaptics.heavy(view)
                    send(AgentGroupRequest(action = "stop", group_id = room.id, request_id = room.run_id)) {}
                }
            })
        }
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        val hasStopNotice = room.stage == "stopped" && room.profiles.any { it.session_id.isNotBlank() }
        if (room.stage != "idle" && !working && !hasStopNotice) {
            Row(Modifier.padding(start = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(groupLabel(room.stage),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium,
                    color = palette.onSurfaceVariant)
            }
        }
        AnimatedVisibility(visible = extraQuery != null && extraCandidates.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                shape = RoundedCornerShape(14.dp),
                color = palette.surface,
                border = BorderStroke(0.5.dp, palette.outlineVariant),
            ) {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 160.dp)) {
                    itemsIndexed(extraCandidates, key = { _, item -> item.stableKey }) { idx, item ->
                        when (item) {
                            is GroupExtraMention.File -> {
                                val file = item.file
                                val name = file.relPath.substringAfterLast('/')
                                val parent = file.relPath.substringBeforeLast('/', "")
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 44.dp)
                                        .clickable {
                                            GroupHaptics.tick(view)
                                            val r = extraFragment
                                            val next = if (r != null) {
                                                val inserted = "@${file.relPath} "
                                                TextFieldValue(
                                                    text.replaceRange(r, inserted),
                                                    TextRange(r.first + inserted.length),
                                                )
                                            } else {
                                                val inserted = "$text@${file.relPath} "
                                                TextFieldValue(inserted, TextRange(inserted.length))
                                            }
                                            draft = next
                                            requester.requestFocus()
                                            keyboard?.show()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(Icons.Rounded.Description, null, Modifier.size(17.dp), tint = palette.secondary)
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                        Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (parent.isNotBlank()) {
                                            Text(parent, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                            is GroupExtraMention.ExternalAgent -> {
                                val sess = item.session
                                val title = sess.title.ifBlank { agentName(sess.tool) }
                                val leaf = sess.cwd.substringAfterLast('/').takeIf { it.isNotBlank() }
                                val meta = listOfNotNull(agentName(sess.tool), leaf).joinToString(" · ")
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 44.dp)
                                        .clickable {
                                            GroupHaptics.tick(view)
                                            val r = extraFragment
                                            if (r != null) {
                                                draft = TextFieldValue(text.removeRange(r), TextRange(r.first))
                                            }
                                            if (sess.session_id !in references && references.size < 3) {
                                                references = references + sess.session_id
                                            }
                                            requester.requestFocus()
                                            keyboard?.show()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    avatars.SessionPortrait(sess, 22.dp)
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                        Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (meta.isNotBlank()) {
                                            Text(meta, style = MaterialTheme.typography.labelSmall,
                                                color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                        if (idx < extraCandidates.lastIndex) {
                            HorizontalDivider(Modifier.padding(start = 38.dp), thickness = 0.5.dp, color = palette.outlineVariant)
                        }
                    }
                }
            }
        }
        if (references.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (id in references) key(id) {
                    val sess = available[id]
                    val label = if (sess == null) tr(R.string.group_invite_offline)
                        else sess.title.ifBlank { agentName(sess.tool) }
                    Surface(
                        onClick = {
                            GroupHaptics.tick(view)
                            references = references - id
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(50),
                        color = palette.secondaryContainer.copy(alpha = 0.7f),
                        contentColor = palette.onSecondaryContainer,
                        border = BorderStroke(0.5.dp, palette.secondary.copy(alpha = 0.28f)),
                    ) {
                        Row(
                            Modifier.heightIn(min = 32.dp).padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (sess != null) avatars.SessionPortrait(sess, 18.dp)
                            Text("@$label", Modifier.widthIn(max = 130.dp),
                                style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(Icons.Rounded.Close, null, Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
            color = palette.surfaceContainerLow, border = BorderStroke(1.dp, border)) {
            Column {
                media?.Draft(!busy)
                rows(
                    expanded,
                    if (media == null) null else ({ media.Picker(!busy) }),
                    { fieldModifier ->
                        TextField(
                            value = draft, readOnly = busy,
                            visualTransformation = remember(aliases, room.members, palette.primary) {
                                DraftMentions(aliases, room.members, palette.primary)
                            },
                            onValueChange = { next ->
                                val listeners = groupTargets(next.text, selected, room.members, aliases)
                                if (listeners != null) {
                                    avatars.typing(room, if (discuss) room.members else listeners.ifEmpty { room.members },
                                        next.text.length - text.length, next.text, next.selection.end)
                                }
                                draft = next
                            },
                            modifier = fieldModifier.heightIn(min = 48.dp, max = 112.dp)
                                .focusRequester(requester)
                                .onFocusChanged {
                                    focused = it.isFocused
                                    if (it.isFocused) onFocus()
                                },
                            textStyle = style, maxLines = 4,
                            placeholder = {
                                Text(tr(when {
                                    working -> R.string.group_interject
                                    targets.isNullOrEmpty() -> R.string.group_ask
                                    discuss -> R.string.group_priority
                                    else -> R.string.group_direct
                                }),
                                    style = style, maxLines = if (expanded) 2 else 1, overflow = TextOverflow.Ellipsis)
                            },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                            ),
                        )
                    },
                    {
                        val options = if (query == null) emptyList() else room.members.filter { tool ->
                            tool.startsWith(query, true) || aliases.any { (name, id) -> id == tool && name.startsWith(query, true) }
                        }
                        val scroll = rememberScrollState()
                        LaunchedEffect(query, selected) { scroll.scrollTo(0) }
                        val showAutoToggle = query == null && targets != null
                        Row(Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.weight(1f).horizontalScroll(scroll),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (query == null && room.members.any { it !in selected }) {
                                    Surface(
                                        onClick = {
                                            GroupHaptics.tick(view)
                                            val cursor = draft.selection.end.coerceIn(0, text.length)
                                            val prefix = text.substring(0, cursor)
                                            val suffix = text.substring(cursor)
                                            val needSpace = prefix.isNotEmpty() && prefix.last().let { c ->
                                                c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "_%+-"
                                            }
                                            val insert = if (needSpace) " @" else "@"
                                            draft = TextFieldValue(prefix + insert + suffix, TextRange(cursor + insert.length))
                                            requester.requestFocus()
                                            keyboard?.show()
                                        },
                                        enabled = !busy,
                                        shape = RoundedCornerShape(50),
                                        color = palette.surface,
                                        contentColor = palette.onSurfaceVariant,
                                        border = BorderStroke(.5.dp, palette.outlineVariant),
                                    ) {
                                        Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Rounded.AlternateEmail, tr(R.string.group_mention), Modifier.size(16.dp))
                                        }
                                    }
                                }
                                // 选人和接话共用一行。已离群的点名保留到用户明确取消，避免误发给所有人。
                                val choices = if (query == null) selected else (options - selected) + selected
                                for (tool in choices) key(tool) {
                                    val active = tool in selected
                                    Surface(
                                        onClick = {
                                            GroupHaptics.tick(view)
                                            selected = if (active) selected - tool else selected + tool
                                            if (fragment != null) {
                                                draft = TextFieldValue(text.removeRange(fragment), TextRange(fragment.first))
                                            }
                                            requester.requestFocus()
                                            keyboard?.show()
                                        },
                                        enabled = !busy, shape = RoundedCornerShape(50),
                                        modifier = Modifier.testTag("group_target_$tool").semantics {
                                            role = Role.Checkbox
                                            toggleableState = ToggleableState(active)
                                        },
                                        color = if (active) palette.primaryContainer else palette.surface,
                                        contentColor = if (active) palette.onPrimaryContainer else palette.onSurface,
                                        border = BorderStroke(.5.dp, if (active) palette.primary.copy(alpha = .26f) else palette.outlineVariant),
                                    ) {
                                        Row(Modifier.heightIn(min = 34.dp).padding(horizontal = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            avatars.Portrait(room, tool, 18.dp)
                                            Text(room.memberName(avatars, tool), modifier = Modifier.widthIn(max = 120.dp),
                                                style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (active) Icon(Icons.Rounded.Close, null, Modifier.size(14.dp))
                                        }
                                    }
                                }
                                if (query == null && targets == null) {
                                    Text(tr(R.string.group_unknown), style = MaterialTheme.typography.labelMedium, color = palette.error)
                                }
                            }
                            if (showAutoToggle) {
                                Surface(
                                    onClick = {
                                        GroupHaptics.tick(view)
                                        discuss = !discuss
                                    }, enabled = !busy,
                                    modifier = Modifier.semantics {
                                        role = Role.Switch
                                        toggleableState = ToggleableState(discuss)
                                    },
                                    shape = RoundedCornerShape(50),
                                    color = if (discuss) palette.primaryContainer else palette.surface,
                                    contentColor = if (discuss) palette.onPrimaryContainer else palette.onSurfaceVariant,
                                    border = BorderStroke(.5.dp, if (discuss) palette.primary.copy(alpha = .28f) else palette.outlineVariant),
                                ) {
                                    Row(Modifier.heightIn(min = 34.dp).padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Icon(if (discuss) Icons.Rounded.Check else Icons.Rounded.Forum, null, Modifier.size(15.dp))
                                        Text(tr(R.string.group_auto), style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    },
                    trailing,
                )
            }
        }
    }
}
