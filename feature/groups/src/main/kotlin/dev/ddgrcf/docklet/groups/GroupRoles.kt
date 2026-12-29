package dev.ddgrcf.docklet.groups

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.proto.v1.AgentGroup
import dev.ddgrcf.docklet.proto.v1.AgentGroupRequest
import dev.ddgrcf.docklet.proto.v1.AgentGroupRoleChange

internal fun validGroupRole(value: String) =
    value.trim().toByteArray().size <= 512 && value.none { it.isISOControl() }

private fun AgentGroup.roleOf(tool: String) = profiles.firstOrNull { it.tool == tool }?.role.orEmpty()

/** 只提交本次改过的职责。服务端按成员比对旧值，讨论中自动建立的工作会话不随表单回写。 */
internal fun AgentGroup.roleRequest(values: Map<String, String>): AgentGroupRequest? {
    if (values.any { (tool, role) -> tool !in members || !validGroupRole(role) }) return null
    val changes = members.mapNotNull { tool ->
        val after = values[tool]?.trim() ?: return@mapNotNull null
        val before = roleOf(tool)
        if (before == after) null else AgentGroupRoleChange(tool = tool, previous_role = before, role = after)
    }
    if (changes.isEmpty()) return null
    return AgentGroupRequest(action = "roles", group_id = id, revision = revision,
        continue_run_id = run_id, role_changes = changes)
}

/** 快捷选项只填写可编辑文字，模型自己理解分工。不会绑定会话、发起任务或更改权限。 */
@Composable
internal fun RolePicker(
    member: String,
    value: String,
    enabled: Boolean,
    custom: () -> Unit,
    choose: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val title = tr(R.string.group_role_for, member)
    val presets = listOf(tr(R.string.group_role_approver), tr(R.string.group_role_executor), tr(R.string.group_role_product))
    val focus = LocalFocusManager.current
    val view = LocalView.current
    Box {
        TextButton(
            onClick = {
                GroupHaptics.tick(view)
                focus.clearFocus()
                expanded = true
            }, enabled = enabled,
            modifier = Modifier.widthIn(max = 104.dp).heightIn(min = 48.dp).semantics { contentDescription = title },
            contentPadding = PaddingValues(horizontal = 6.dp), shape = RoundedCornerShape(10.dp),
        ) {
            Text(value.ifBlank { tr(R.string.group_role_pick) }, modifier = Modifier.weight(1f, fill = false),
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
            Icon(Icons.Rounded.ExpandMore, null, Modifier.size(16.dp))
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            for (role in presets) {
                DropdownMenuItem(text = { Text(role) },
                    trailingIcon = if (role != value) null else ({ Icon(Icons.Rounded.Check, null) }),
                    onClick = {
                        GroupHaptics.tick(view)
                        expanded = false
                        choose(role)
                    })
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text(tr(R.string.group_role_custom)) },
                onClick = {
                    GroupHaptics.tick(view)
                    expanded = false
                    custom()
                })
            if (value.isNotEmpty()) DropdownMenuItem(text = { Text(tr(R.string.group_role_clear)) },
                onClick = {
                    GroupHaptics.tick(view)
                    expanded = false
                    choose("")
                })
        }
    }
}

@Composable
internal fun RoleField(value: String, enabled: Boolean = true, focus: Boolean = false, change: (String) -> Unit) {
    val requester = remember { FocusRequester() }
    val valid = validGroupRole(value)
    OutlinedTextField(value, change, Modifier.fillMaxWidth().focusRequester(requester), enabled = enabled,
        singleLine = true, shape = RoundedCornerShape(12.dp), label = { Text(tr(R.string.group_member_role)) },
        trailingIcon = if (value.isBlank()) null else ({
            IconButton({ change("") }, enabled = enabled) { Icon(Icons.Rounded.Clear, tr(R.string.group_role_clear)) }
        }),
        isError = !valid, supportingText = if (valid) null else ({ Text(tr(R.string.group_member_role_error)) }))
    LaunchedEffect(focus) { if (focus) requester.requestFocus() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupRoles(
    room: AgentGroup,
    initialTool: String?,
    avatars: GroupFaces,
    busy: Boolean,
    failed: Boolean,
    dismiss: () -> Unit,
    save: (AgentGroupRequest) -> Unit,
) {
    var custom by rememberSaveable(room.id) { mutableStateOf<String?>(null) }
    val values = remember(room.id) { mutableStateMapOf<String, String>() }
    val command = room.roleRequest(values)
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val locked by rememberUpdatedState(busy)
    val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        confirmValueChange = { it != SheetValue.Hidden || !locked })
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = sheet, sheetGesturesEnabled = !busy,
        containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(bottom = 12.dp)) {
                Text(tr(R.string.group_roles), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(tr(R.string.group_roles_hint), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                Spacer(Modifier.height(14.dp))
                for (tool in room.members.sortedBy { it != initialTool }) key(tool) {
                    val name = room.memberName(avatars, tool)
                    val value = values[tool] ?: room.roleOf(tool)
                    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        avatars.Portrait(room, tool, 40.dp)
                        Column(Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (name != agentName(tool)) Text(agentName(tool), style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant)
                        }
                        RolePicker(name, value, !busy, custom = { custom = tool }) {
                            values[tool] = it
                            custom = null
                        }
                    }
                    if (custom == tool || !validGroupRole(value)) {
                        RoleField(value, enabled = !busy, focus = custom == tool) { values[tool] = it }
                    }
                }
                if (room.run_id.isNotEmpty()) Text(tr(R.string.group_roles_active),
                    Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                if (failed) Text(tr(R.string.group_roles_failed), Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = colors.error)
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            else HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val shape = RoundedCornerShape(10.dp)
                OutlinedButton({
                    GroupHaptics.tick(view)
                    dismiss()
                }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp), shape = shape) {
                    Text(tr(R.string.group_dismiss))
                }
                Button({
                    GroupHaptics.confirm(view)
                    command?.let(save)
                }, enabled = !busy && command != null,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = shape) {
                    Text(tr(R.string.group_roles_save))
                }
            }
        }
    }
}
