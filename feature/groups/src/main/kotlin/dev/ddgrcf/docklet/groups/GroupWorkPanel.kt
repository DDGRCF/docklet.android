package dev.ddgrcf.docklet.groups

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
private fun WorkItem.label(names: Map<String, String>): String {
    val from = names[peer] ?: agentName(peer)
    return when (kind) {
        "review" -> tr(R.string.work_review, from)
        "revise" -> tr(R.string.work_revise, from)
        "handoff" -> tr(R.string.work_handoff, from)
        "run" -> tr(R.string.work_run, title)
        else -> title.ifBlank { tr(R.string.team_task) }
    }
}

@Composable
private fun WorkItem.status(states: Map<String, String>): String {
    val live = states[member]
    if (state == "running" && (live == "approval" || live == "input")) return sessionState(live)
    return when (state) {
        "running" -> tr(R.string.work_running)
        "waiting" -> tr(R.string.work_waiting)
        "pending" -> tr(R.string.work_pending)
        "done" -> tr(R.string.work_done)
        "blocked" -> tr(R.string.work_blocked)
        "superseded", "amended" -> tr(R.string.work_changed)
        "failure", "interrupted", "stopped", "limit" -> teamLabel(state)
        else -> tr(R.string.work_unfinished)
    }
}

@Composable
internal fun WorkButton(
    summary: WorkSummary,
    names: Map<String, String>,
    historical: Boolean,
    open: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val current = summary.current
    val problem = current?.state in setOf("blocked", "failure", "limit", "interrupted")
    val accent = if (problem) colors.error else colors.primary
    val preview = when {
        current == null -> tr(R.string.work_done)
        current.state == "blocked" && current.kind == "step" && current.title.isEmpty() && current.note.isNotBlank() ->
            current.status(emptyMap()) + " · " + current.note
        current.state == "running" -> listOfNotNull(names[current.member], current.label(names)).joinToString(" · ")
        else -> current.status(emptyMap()) + " · " + current.label(names)
    }
    val tag = if (historical) "group_work_" + summary.topic else "group_work"
    Surface(
        onClick = open,
        modifier = Modifier.fillMaxWidth().padding(horizontal = if (historical) 0.dp else 16.dp)
            .padding(vertical = 4.dp).testTag(tag),
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainerLow,
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(when {
                current == null -> Icons.Rounded.CheckCircle
                problem -> Icons.Rounded.ErrorOutline
                else -> Icons.Rounded.Checklist
            }, contentDescription = null, modifier = Modifier.size(20.dp), tint = accent)
            Text(tr(R.string.work_count, summary.completed, summary.items.size),
                style = MaterialTheme.typography.labelLarge, color = accent)
            Text(preview, Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = colors.onSurfaceVariant)
            Icon(Icons.Rounded.ChevronRight, contentDescription = null,
                tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupWorkPanel(
    summary: WorkSummary,
    names: Map<String, String>,
    states: Map<String, String>,
    offline: Boolean,
    dismiss: () -> Unit,
    locate: (Long) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = sheet, containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr(R.string.work_progress), Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge)
                Text(tr(R.string.work_fraction, summary.completed, summary.items.size),
                    style = MaterialTheme.typography.labelLarge, color = colors.primary)
                IconButton(onClick = dismiss) {
                    Icon(Icons.Rounded.Close, tr(R.string.work_close))
                }
            }
            if (offline) Text(tr(R.string.group_offline), Modifier.padding(horizontal = 20.dp),
                color = colors.error, style = MaterialTheme.typography.bodySmall)
            LinearProgressIndicator(
                progress = { summary.completed.toFloat() / summary.items.size },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            )
            val (finished, remaining) = summary.items.withIndex().partition { it.value.state == "done" }
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(bottom = 16.dp)) {
                for ((heading, rows) in listOf(R.string.work_unfinished to remaining, R.string.work_done to finished)) {
                    if (rows.isEmpty()) continue
                    item(key = "section_" + heading) {
                        Text(tr(heading), Modifier.padding(horizontal = 20.dp, vertical = 10.dp).semantics { heading() },
                            style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                    }
                    items(rows.size, key = { rows[it].index }) { pos ->
                        val (index, row) = rows[pos]
                        WorkLine(index, row, names, states, locate)
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkLine(index: Int, item: WorkItem, names: Map<String, String>, states: Map<String, String>, locate: (Long) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val status = item.status(states)
    val owner = item.member.takeIf { it.isNotEmpty() }?.let { names[it] ?: agentName(it) }
    val tint = when (item.state) {
        "done", "running" -> colors.primary
        "blocked", "failure" -> colors.error
        else -> colors.onSurfaceVariant
    }
    val icon = when (item.state) {
        "done" -> Icons.Rounded.CheckCircle
        "running" -> Icons.Rounded.PlayCircleOutline
        "pending" -> Icons.Rounded.RadioButtonUnchecked
        "waiting" -> Icons.Rounded.Schedule
        "blocked", "failure" -> Icons.Rounded.ErrorOutline
        else -> Icons.Rounded.PauseCircleOutline
    }
    // 读屏时将标题、负责人和进度作为一项读出。只有能定位证据的行才提供点击动作。
    val action = if (item.evidence != null) Modifier.clickable(role = Role.Button,
        onClickLabel = tr(R.string.work_locate)) { locate(item.evidence) }
        else Modifier.semantics(mergeDescendants = true) {}
    Row(
        Modifier.fillMaxWidth().testTag("work_row_" + index).then(action)
            .heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.label(names), style = MaterialTheme.typography.titleSmall)
            Text(listOfNotNull(owner, status).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = tint)
            if (item.note.isNotBlank()) Text(item.note, color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (item.evidence != null) Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), colors.onSurfaceVariant)
    }
}
