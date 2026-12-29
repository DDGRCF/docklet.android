package dev.ddgrcf.docklet.groups

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.proto.v1.AgentGroupMember
import dev.ddgrcf.docklet.proto.v1.AgentGroupSession

/** 共用一份选择草稿。聊天页直接提交，群设置页交给外层表单统一保存。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupInvites(
    sessions: List<AgentGroupSession>,
    members: List<String>,
    profiles: List<AgentGroupMember>,
    avatars: GroupFaces,
    busy: Boolean = false,
    failed: Boolean = false,
    dismiss: () -> Unit,
    apply: (List<String>, List<AgentGroupMember>) -> Unit,
) {
    val existing = profiles.associateBy { it.tool }
    var changes by remember { mutableStateOf(emptyMap<String, AgentGroupMember>()) }
    var replacing by remember { mutableStateOf<AgentGroupSession?>(null) }
    var search by remember { mutableStateOf("") }
    val query = search.trim()
    val visible = sessions.filter { session ->
        query.isEmpty() || session.title.contains(query, true) || session.tool.contains(query, true) ||
            session.cwd.contains(query, true)
    }
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val shape = RoundedCornerShape(12.dp)
    val locked by rememberUpdatedState(busy)
    val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        confirmValueChange = { it != SheetValue.Hidden || !locked })

    fun member(tool: String) = changes[tool] ?: existing[tool]?.takeIf { tool in members }
    fun select(session: AgentGroupSession) {
        val tool = session.tool
        val original = existing[tool] ?: AgentGroupMember(tool = tool)
        changes = if (tool in members && original.matches(session)) changes - tool
            else changes + (tool to original.link(session))
    }
    fun toggle(session: AgentGroupSession) {
        val tool = session.tool
        val current = member(tool)
        when {
            current?.matches(session) == true -> {
                // 撤销刚邀请的新成员时恢复原有的选择和模型。已关联的成员只解除绑定。
                val original = existing[tool]
                changes = if (tool in members && original != null && original.session_id.isNotBlank())
                    changes + (tool to original.unlink()) else changes - tool
            }
            current != null && (current.session_id.isNotBlank() || current.model.isNotBlank()) -> replacing = session
            else -> select(session)
        }
    }

    ModalBottomSheet(onDismissRequest = dismiss, sheetState = sheet, sheetGesturesEnabled = !busy, containerColor = colors.surface) {
        val focus = LocalFocusManager.current
        val panel = if (replacing != null) Modifier.clearAndSetSemantics {} else Modifier
        Column(panel.fillMaxWidth().navigationBarsPadding()) {
            Row(Modifier.padding(horizontal = 20.dp).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.group_invite_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                val count = sessions.count { member(it.tool)?.matches(it) == true }
                Text(tr(R.string.group_count, count), style = MaterialTheme.typography.labelMedium, color = colors.primary)
            }
            if (sessions.size > 4) OutlinedTextField(
                value = search, enabled = !busy, onValueChange = { search = it }, singleLine = true, shape = shape,
                placeholder = { Text(tr(R.string.group_invite_search)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, Modifier.size(20.dp)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.surfaceContainerLow,
                    unfocusedContainerColor = colors.surfaceContainerLow,
                    unfocusedBorderColor = colors.outlineVariant,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            )
            LazyColumn(
                Modifier.weight(1f, fill = false).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (visible.isEmpty()) item {
                    Text(tr(if (sessions.isEmpty()) R.string.group_invite_empty else R.string.group_invite_no_results),
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                items(visible, key = { it.session_id }) { session ->
                    SessionChoice(session, avatars, selected = member(session.tool)?.matches(session) == true) {
                        focus.clearFocus()
                        if (!busy) toggle(session)
                    }
                }
                if (sessions.isNotEmpty()) item {
                    Text(tr(R.string.group_invite_hint), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant)
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            else HorizontalDivider(thickness = 0.5.dp)
            if (failed) Text(tr(R.string.group_failed), Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                color = colors.error, style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton({
                    GroupHaptics.tick(view)
                    dismiss()
                }, enabled = !busy, shape = shape, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(tr(R.string.group_dismiss))
                }
                Button({
                    GroupHaptics.confirm(view)
                    apply((members + changes.keys).distinct(), profiles.filterNot { it.tool in changes } + changes.values)
                }, enabled = !busy, shape = shape, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text(tr(R.string.group_member_apply))
                }
            }
        }
    }
    replacing?.let { next ->
        val agent = agentName(next.tool)
        AlertDialog(
            onDismissRequest = { replacing = null },
            containerColor = colors.surface,
            title = { Text(tr(R.string.group_invite_replace_title, agent)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr(R.string.group_invite_replace_body, agent, next.title.ifBlank { agent }))
                    if (next.cwd.isNotBlank()) Text(next.cwd, style = MaterialTheme.typography.bodySmall)
                }
            },
            dismissButton = { TextButton({ replacing = null }) { Text(tr(R.string.group_dismiss)) } },
            confirmButton = {
                TextButton({
                    GroupHaptics.heavy(view)
                    select(next)
                    replacing = null
                }) { Text(tr(R.string.group_invite_replace)) }
            },
        )
    }
}
