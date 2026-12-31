package dev.ddgrcf.docklet.groups

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ddgrcf.docklet.proto.v1.AgentGroup
import dev.ddgrcf.docklet.proto.v1.AgentGroupName
import dev.ddgrcf.docklet.proto.v1.AgentGroupRequest
import dev.ddgrcf.docklet.proto.v1.GroupBoard
import dev.ddgrcf.docklet.proto.v1.GroupRecord
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

private val scheduleFormat = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm xxx", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)
internal fun teamTime(ms: Long, offset: Long = 480): String = if (ms <= 0) "" else
    Instant.ofEpochMilli(ms).atOffset(ZoneOffset.ofTotalSeconds(offset.toInt() * 60)).format(scheduleFormat)
internal fun parseTeamTime(text: String) = runCatching { OffsetDateTime.parse(text.trim(), scheduleFormat) }.getOrNull()

internal fun AgentGroup.renameRequest(title: String, names: Map<String, String>): AgentGroupRequest? {
    val next = title.trim()
    if (next.isEmpty() || next.toByteArray().size > 120 || next.any { it.isISOControl() }) return null
    val seen = mutableSetOf<String>()
    val changes = members.mapNotNull { tool ->
        val previous = profiles.firstOrNull { it.tool == tool }?.name.orEmpty()
        val name = names[tool]?.trim() ?: previous
        if (name.isNotEmpty() && (name.toByteArray().size > 48 || !name.matches(Regex("""[\p{L}\p{N}_-]+""")) ||
            !seen.add(name.lowercase()) || (name.lowercase() in listOf("pi","codex","claude","human") && !name.equals(tool,true)))) return null
        if (name != previous) AgentGroupName(tool = tool, name = name) else null
    }
    if (changes.isEmpty() && next == name) return null
    return AgentGroupRequest(action = "rename", group_id = id, revision = revision,
        continue_run_id = run_id, name = next, display_names = changes)
}

private val plans = listOf("plan", "reminder", "rule")
private val notes = listOf("fact", "task", "decision", "experience", "personal", "role")

internal fun GroupBoard.hasActivePlans() = records.any { it.kind in plans && it.state == "active" }

private const val LOG_TAB = 4

@Composable
internal fun TeamPanel(room: AgentGroup, avatars: GroupFaces, compactions: List<MemberCompaction>,
    showLog: Boolean, busy: Boolean, failed: Boolean, back: () -> Unit,
    send: (AgentGroupRequest, () -> Unit) -> Unit) {
    val board = room.board ?: GroupBoard()
    var tab by remember {
        mutableIntStateOf(when {
            showLog -> LOG_TAB
            board.records.any { it.kind in plans && it.state == "pending" } -> 1
            else -> 0
        })
    }
    var query by remember { mutableStateOf("") }
    var edit by remember { mutableStateOf<GroupRecord?>(null) }
    var deleting by remember { mutableStateOf<GroupRecord?>(null) }
    val idle = room.run_id.isEmpty() && !busy
    fun save(r: GroupRecord, op: String) {
        send(AgentGroupRequest(action = "board", group_id = room.id, revision = room.revision,
            record = r.copy(operation = op))) { edit = null; deleting = null }
    }
    val close = { if (!busy) { if (edit == null) back() else edit = null } }
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(close, enabled = !busy) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr(R.string.group_back)) }
                    Text(tr(R.string.team_board), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (tab < 2 && edit == null) TextButton({
                        edit = GroupRecord(kind = if (tab == 1) "plan" else "fact", offset_minutes = 480, repeat_mode = "once")
                    }, enabled = idle) { Text(tr(R.string.team_new)) }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (failed) Text(tr(R.string.group_failed), color = MaterialTheme.colorScheme.error)
                if (room.run_id.isNotEmpty()) Text(tr(R.string.team_running), style = MaterialTheme.typography.bodySmall)
                val editing = edit
                if (editing != null) {
                    val stale = editing.id != 0L && board.records.none { it == editing }
                    if (stale) Text(tr(R.string.team_conflict), color = MaterialTheme.colorScheme.error)
                    key(editing) { TeamEditor(room, editing, idle && !stale) { save(it, if (it.id == 0L) "create" else "edit") } }
                } else {
                    val tabs = rememberScrollState(if (showLog) Int.MAX_VALUE else 0)
                    Row(Modifier.horizontalScroll(tabs), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(R.string.team_memory, R.string.team_plans, R.string.team_rename, R.string.team_policy, R.string.team_log).forEachIndexed { i, label ->
                            FilterChip(tab == i, { tab = i; query = "" }, { Text(tr(label)) })
                        }
                    }
                    when (tab) {
                        2 -> RenamePanel(room, busy) { send(it, back) }
                        3 -> PolicyPanel(board, idle) { policy ->
                            send(AgentGroupRequest(action = "policy", group_id = room.id, revision = room.revision, policy = policy), back)
                        }
                        LOG_TAB -> LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (compactions.isNotEmpty()) {
                                item {
                                    Text(tr(R.string.team_compaction_title), style = MaterialTheme.typography.titleSmall)
                                    Text(tr(R.string.team_compaction_scope), style = MaterialTheme.typography.bodySmall)
                                }
                                items(compactions, key = { it.tool }) {
                                    CompactionCard(room.memberName(avatars, it.tool), it.stats)
                                }
                            }
                            if (board.loaded.isNotEmpty()) item {
                                Text(tr(R.string.team_loaded), style = MaterialTheme.typography.titleSmall)
                                Text(board.loaded.joinToString("\n"))
                            }
                            if (board.log.isEmpty() && board.loaded.isEmpty() && compactions.isEmpty()) {
                                item { Text(tr(R.string.team_empty)) }
                            }
                            items(board.log) { log ->
                                Text("#${log.record_id} · ${teamLabel(log.status)} · ${teamTime(log.time_ms)}", style = MaterialTheme.typography.labelMedium)
                                Text(log.summary)
                                HorizontalDivider()
                            }
                        }
                        else -> {
                            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text(tr(R.string.team_search)) })
                            val visible = board.records.filter {
                                (it.kind in plans) == (tab == 1) && ("${it.title} ${it.body} ${it.tags.joinToString()} #${it.id}").contains(query.trim(), true)
                            }.sortedByDescending { if (it.state == "pending") 2 else if (it.pinned) 1 else 0 }
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
                                if (visible.isEmpty()) item { Text(tr(R.string.team_empty)) }
                                items(visible, key = { it.id }) { r ->
                                    RecordCard(r, board, idle) { item, op ->
                                        when (op) {
                                            "delete" -> deleting = item
                                            "edit" -> edit = item
                                            else -> save(item, op)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        deleting?.let { target ->
            AlertDialog({ deleting = null }, title = { Text(tr(R.string.team_delete_confirm)) },
                text = { Text(target.title) }, confirmButton = {
                    TextButton({ save(target, "delete") }, enabled = idle && target in board.records) { Text(tr(R.string.team_delete)) }
                }, dismissButton = { TextButton({ deleting = null }) { Text(tr(R.string.group_dismiss)) } })
        }
    }
}

@Composable
private fun RecordCard(r: GroupRecord, board: GroupBoard, enabled: Boolean, act: (GroupRecord, String) -> Unit) {
    var history by remember { mutableStateOf(false) }
    val versions = board.history.filter { it.id == r.id }
    val pending = r.state == "pending"
    val expired = r.expires_ms > 0 && r.expires_ms <= System.currentTimeMillis()
    val state = if (expired) "expired" else r.state
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(listOf("#${r.id}", teamLabel(r.kind), teamLabel(state), r.owner, if (pending) teamLabel(r.operation) else "")
                .filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text((if (r.pinned) "★ " else "") + r.title, style = MaterialTheme.typography.titleMedium)
            Text(r.body)
            if (r.tags.isNotEmpty()) Text(r.tags.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.labelMedium)
            if (r.stop_when.isNotBlank()) Text(tr(R.string.team_goal) + " · " + r.stop_when)
            if (r.kind in plans) {
                Text(tr(R.string.team_runs) + " " + r.runs + (if (r.max_runs > 0) " / ${r.max_runs}" else "") +
                    if (r.failures > 0) " · " + tr(R.string.team_errors) + " " + r.failures else "")
                if (r.run_now) Text(tr(R.string.team_queued))
                else if (state == "active" && r.due_ms in 1..System.currentTimeMillis()) Text(tr(R.string.team_overdue))
            }
            if (r.due_ms > 0) Text("${teamTime(r.due_ms, r.offset_minutes)} · ${teamLabel(r.repeat_mode)}" +
                if (r.repeat_mode == "interval") " ${r.interval_ms / 60000} min" else "")
            if (r.kind == "rule") Text("#${r.parent_id} · ${teamLabel(r.condition)}")
            if (r.kind == "plan" || r.kind == "rule") {
                Text((r.members.ifEmpty { listOf(tr(R.string.team_all)) }).joinToString(" · ") +
                    if (r.discuss) " · ${tr(R.string.team_discuss)}" else "")
            }
            if (r.expires_ms > 0) Text("≤ ${teamTime(r.expires_ms, r.offset_minutes)}")
            if (r.checkpoint.isNotEmpty() && r.kind in plans) Text(tr(R.string.team_checkpoint) + " · " + r.checkpoint)
            Text("${tr(R.string.team_source)} · ${teamLabel(r.source)} · #${r.topic} · v${r.version}", style = MaterialTheme.typography.bodySmall)
            val ops = buildList {
                if (pending) add("approve") else {
                    add("edit")
                    if (r.kind in plans && !expired && state != "revoked" && (r.max_runs == 0L || r.runs < r.max_runs)) {
                        add(if (state == "active") "pause" else "resume")
                        add("run")
                    }
                    if (r.kind == "task" && state == "active") add("done")
                    if (state == "active") add("revoke")
                }
                add("delete")
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                for (op in ops) TextButton({ act(r, op) }, enabled = enabled) { Text(teamLabel(op)) }
                if (versions.isNotEmpty()) TextButton({ history = !history }) { Text(tr(R.string.team_history)) }
            }
            if (history) versions.forEach { past ->
                HorizontalDivider()
                Text("v${past.version} · ${past.title}\n${past.body}")
                TextButton({ act(past, "restore") }, enabled = enabled) { Text(tr(R.string.team_restore)) }
            }
        }
    }
}

@Composable
private fun Field(value: String, label: String, lines: Int = 1, change: (String) -> Unit) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), singleLine = lines == 1, minLines = lines, label = { Text(label) })
}

@Composable
private fun Pick(keys: List<String>, chosen: List<String>, select: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        keys.forEach { key -> FilterChip(key in chosen, { select(key) }, { Text(teamLabel(key)) }) }
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, change)
    }
}

@Composable
private fun RenamePanel(room: AgentGroup, busy: Boolean, submit: (AgentGroupRequest) -> Unit) {
    val original = remember { room }
    var title by remember { mutableStateOf(room.name) }
    var names by remember { mutableStateOf(room.members.associateWith { tool -> room.profiles.find { it.tool == tool }?.name.orEmpty() }) }
    val changed = room.members != original.members || room.name != original.name || room.members.any { tool ->
        original.profiles.find { it.tool == tool }?.name.orEmpty() != room.profiles.find { it.tool == tool }?.name.orEmpty()
    }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tr(if (changed) R.string.team_conflict else R.string.team_name_hint))
        Field(title, tr(R.string.group_name)) { title = it }
        names.forEach { (tool, name) -> Field(name, agentName(tool)) { names = names + (tool to it) } }
        val req = room.renameRequest(title, names)
        Button({ req?.let(submit) }, enabled = req != null && !busy && !changed) { Text(tr(R.string.team_save)) }
    }
}

@Composable
private fun PolicyPanel(board: GroupBoard, enabled: Boolean, submit: (GroupBoard) -> Unit) {
    var mode by remember { mutableStateOf(board.autonomy.ifEmpty { "team" }) }
    var paused by remember { mutableStateOf(board.paused) }
    var daily by remember { mutableStateOf((board.daily_limit.takeIf { it > 0 } ?: 24).toString()) }
    var turns by remember { mutableStateOf((board.turn_limit.takeIf { it > 0 } ?: 9).toString()) }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Pick(listOf("manual","team","auto"), listOf(mode)) { mode = it }
        Text(tr(when (mode) { "manual" -> R.string.team_manual_hint; "auto" -> R.string.team_auto_hint; else -> R.string.team_team_hint }))
        Toggle(tr(R.string.team_paused_all), paused) { paused = it }
        Field(daily, tr(R.string.team_daily_limit)) { daily = it }
        Field(turns, tr(R.string.team_turn_limit)) { turns = it }
        val used = if (board.budget_day == System.currentTimeMillis() / 86400000L) board.used else 0
        Text(tr(R.string.team_used) + " · " + used)
        Button({ submit(GroupBoard(autonomy = mode, paused = paused, daily_limit = daily.toLong(), turn_limit = turns.toLong())) },
            enabled = enabled && (daily.toLongOrNull() ?: 0) in 1L..100L && (turns.toLongOrNull() ?: 0) in 1L..24L) {
            Text(tr(R.string.team_save))
        }
    }
}

@Composable
private fun TeamEditor(room: AgentGroup, original: GroupRecord, enabled: Boolean, save: (GroupRecord) -> Unit) {
    var r by remember { mutableStateOf(original) }
    var due by remember { mutableStateOf(teamTime(r.due_ms.takeIf { it > 0 } ?: (System.currentTimeMillis() + 3600000), r.offset_minutes)) }
    var expiry by remember { mutableStateOf(teamTime(r.expires_ms, r.offset_minutes)) }
    var minutes by remember { mutableStateOf((r.interval_ms.takeIf { it > 0 }?.div(60000) ?: 60).toString()) }
    var count by remember { mutableStateOf(if (r.max_runs > 0) r.max_runs.toString() else "") }
    var tags by remember { mutableStateOf(r.tags.joinToString(", ")) }
    val keywords = tags.split(',', '，').map(String::trim).filter(String::isNotEmpty).distinct()
    val planned = r.kind in plans
    val timed = r.kind in listOf("plan", "reminder")
    val owned = r.kind in listOf("personal", "role")
    val time = parseTeamTime(due)
    val expires = parseTeamTime(expiry)
    val parents = room.board?.records.orEmpty().filter { it.kind == "plan" && it.state != "pending" }
    val interval = minutes.toLongOrNull() ?: 0
    val valid = keywords.size <= 8 && keywords.all { it.toByteArray().size <= 48 } &&
        (!planned || count.isBlank() || (count.toLongOrNull() ?: 0L) in (r.runs + 1)..100000L) &&
        r.stop_when.toByteArray().size <= 512 && r.title.isNotBlank() && r.title.trim().toByteArray().size <= 120 &&
        r.body.isNotBlank() && r.body.trim().toByteArray().size <= 2048 &&
        (!owned || r.owner in room.members) && (r.kind != "role" || validGroupRole(r.body)) &&
        (!timed || (time != null && time.offset.totalSeconds / 60 in -720..840 && time.toInstant().toEpochMilli() > 0 &&
            (r.repeat_mode != "interval" || interval in 1L..525600L))) &&
        (r.kind != "rule" || (parents.any { it.id == r.parent_id } && r.condition.isNotEmpty())) &&
        (expiry.isBlank() || (expires != null && expires.toInstant().toEpochMilli() > System.currentTimeMillis() &&
            (!timed || time == null || expires.isAfter(time))))
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (r.id == 0L) Pick(if (planned) plans else notes, listOf(r.kind)) {
            r = GroupRecord(kind = it, title = r.title, body = r.body, offset_minutes = 480, repeat_mode = "once")
            if (it == "role") expiry = ""
        }
        Text(tr(R.string.team_scope_hint), style = MaterialTheme.typography.bodySmall)
        Field(r.title, tr(R.string.team_title)) { r = r.copy(title = it) }
        Field(r.body, tr(R.string.team_body), if (r.kind == "role") 1 else 3) { r = r.copy(body = it) }
        Field(tags, tr(R.string.team_tags)) { tags = it }
        if (planned) Field(count, tr(R.string.team_times)) { count = it }
        if (r.kind == "plan") Field(r.stop_when, tr(R.string.team_goal)) { r = r.copy(stop_when = it) }
        if (owned) {
            Text(tr(R.string.team_owner))
            Pick(room.members, listOf(r.owner)) { r = r.copy(owner = it) }
        }
        if (!planned && r.kind != "role") Toggle(tr(R.string.team_pin), r.pinned) { r = r.copy(pinned = it) }
        if (timed) {
            Pick(listOf("once","daily","weekdays","weekly","interval"), listOf(r.repeat_mode)) { r = r.copy(repeat_mode = it) }
            if (r.repeat_mode == "interval") Field(minutes, tr(R.string.team_minutes)) { minutes = it }
            Field(due, tr(R.string.team_time)) { due = it }
        }
        if (r.kind == "rule") {
            Text(tr(R.string.team_rule_hint))
            Text(tr(R.string.team_parent))
            parents.forEach { p -> FilterChip(r.parent_id == p.id, { r = r.copy(parent_id = p.id) }, { Text(p.title) }) }
            Pick(listOf("success","failure"), listOf(r.condition)) { r = r.copy(condition = it) }
        }
        if (r.kind == "plan" || r.kind == "rule") {
            Text(tr(R.string.team_members))
            Pick(room.members, r.members) { r = r.copy(members = if (it in r.members) r.members - it else r.members + it) }
            Toggle(tr(R.string.team_discuss), r.discuss) { r = r.copy(discuss = it) }
        }
        if (r.kind != "role") {
            Field(expiry, tr(R.string.team_expires)) { expiry = it }
            Text(tr(R.string.team_timezone), style = MaterialTheme.typography.bodySmall)
        }
        if (!valid && r.title.isNotBlank() && r.body.isNotBlank()) Text(tr(R.string.team_missing), color = MaterialTheme.colorScheme.error)
        Button({
            save(r.copy(tags = keywords, max_runs = count.toLongOrNull() ?: 0, due_ms = if (timed) time?.toInstant()?.toEpochMilli() ?: 0 else 0,
                offset_minutes = time?.offset?.totalSeconds?.toLong()?.div(60) ?: 480L,
                expires_ms = expires?.toInstant()?.toEpochMilli() ?: 0L,
                interval_ms = if (r.repeat_mode == "interval") interval * 60000L else 0L))
        }, enabled = valid && enabled) { Text(tr(R.string.team_save)) }
    }
}
