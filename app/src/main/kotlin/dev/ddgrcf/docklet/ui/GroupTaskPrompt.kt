package dev.ddgrcf.docklet.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.data.GroupTaskInput
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras

/** 首轮保留人说的原话。后续接话只留一行来源，按需展开本轮实际收到的公开回复。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GroupTaskPrompt(task: GroupTaskInput, onLongPressText: (String, String?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val extras = DockletThemeExtras.colors
    val haptic = LocalHapticFeedback.current
    val missing = if (task.missing.isEmpty()) "" else stringResource(R.string.group_task_missing, task.missing.joinToString("、"))
    var open by rememberSaveable(task) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().testTag("group_task_input"), horizontalAlignment = Alignment.End) {
        val expandable = task.followUp && (task.body.isNotBlank() || task.missing.isNotEmpty())
        val toggle = if (expandable) Modifier.clickable { open = !open }.heightIn(min = 42.dp) else Modifier
        val names = task.replies.map { it.author }.distinct().joinToString("、")
        val label = when {
            task.groupRoles.isNotEmpty() -> stringResource(R.string.group_task_roles)
            task.history == GroupTaskInput.Lookup.Found -> stringResource(R.string.group_task_history, task.replies.size)
            task.history == GroupTaskInput.Lookup.Empty -> stringResource(R.string.group_task_history_empty)
            task.history == GroupTaskInput.Lookup.Failed -> stringResource(R.string.group_task_history_failed)
            task.history == GroupTaskInput.Lookup.Records -> stringResource(R.string.group_task_records)
            task.history == GroupTaskInput.Lookup.Guide || task.history == GroupTaskInput.Lookup.Correction ->
                stringResource(R.string.group_task_guide)
            !task.followUp -> stringResource(R.string.group_task_from, task.member)
            names.isNotBlank() -> stringResource(R.string.group_task_review_peers, task.member, names)
            else -> stringResource(R.string.group_task_review, task.member)
        }
        Row(Modifier.widthIn(max = 320.dp).then(toggle).padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.Forum, null, Modifier.size(15.dp), tint = colors.primary)
            Text(if (task.role.isBlank() || task.followUp) label else "$label · ${task.role}",
                modifier = Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (expandable) Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
        }
        AnimatedVisibility(visible = !task.followUp || (expandable && open)) {
            Surface(Modifier.widthIn(max = 320.dp), shape = RoundedCornerShape(20.dp), color = extras.userBubble,
                border = BorderStroke(.5.dp, extras.userBubbleBorder)) {
                Column(Modifier.combinedClickable(onClick = { if (task.followUp) open = false }, onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPressText(task.body.ifBlank { missing }, null)
                }).padding(horizontal = 15.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (task.question.isNotBlank()) Text(task.question, style = MaterialTheme.typography.bodyLarge, color = extras.onUserBubble)
                    for (file in task.files) Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(Icons.Rounded.AttachFile, null, Modifier.size(16.dp), tint = extras.onUserBubble)
                        Text(file, style = MaterialTheme.typography.bodySmall, color = extras.onUserBubble,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    for (role in task.groupRoles) {
                        val text = role.text.ifBlank { stringResource(R.string.group_task_no_role) }
                        Text("${role.author} · $text", style = MaterialTheme.typography.bodyMedium, color = extras.onUserBubble)
                    }
                    if (missing.isNotEmpty()) Text(missing, style = MaterialTheme.typography.bodySmall,
                        color = extras.onUserBubble)
                    for ((index, reply) in task.replies.withIndex()) {
                        if (index > 0 || task.groupRoles.isNotEmpty() || task.question.isNotBlank() || task.files.isNotEmpty() || missing.isNotEmpty()) {
                            HorizontalDivider(color = extras.userBubbleBorder, thickness = .5.dp)
                        }
                        Text(reply.author, style = MaterialTheme.typography.labelMedium, color = extras.onUserBubble)
                        Text(reply.text, style = MaterialTheme.typography.bodyMedium, color = extras.onUserBubble)
                    }
                }
            }
        }
    }
}
