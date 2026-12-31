package dev.ddgrcf.docklet.groups

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.proto.v1.AgentGroup
import dev.ddgrcf.docklet.proto.v1.AgentGroupMember
import dev.ddgrcf.docklet.proto.v1.AgentGroupRequest
import dev.ddgrcf.docklet.proto.v1.AgentGroupResponse
import dev.ddgrcf.docklet.proto.v1.AgentGroupSession
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupEditor(
    room: AgentGroup?,
    snapshot: AgentGroupResponse,
    initialTool: String?,
    openSession: (AgentGroupSession) -> Unit,
    avatars: GroupAvatars,
    busy: Boolean,
    failed: Boolean,
    offline: Boolean,
    dismiss: () -> Unit,
    commit: (AgentGroupRequest, () -> Unit) -> Unit,
) {
    val available = snapshot.available
    var profiles by remember { mutableStateOf(room?.profiles.orEmpty()) }
    var target by remember { mutableStateOf(initialTool) }
    var roleTarget by remember { mutableStateOf<String?>(null) }
    var inviting by remember { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf(room?.name.orEmpty()) }
    var members by rememberSaveable { mutableStateOf(room?.members.orEmpty().toList()) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val createId = rememberSaveable { UUID.randomUUID().toString() }
    val faces = remember(avatars, createId) { avatars.draft() }
    val preview = AgentGroup(id = room?.id ?: createId, members = members, profiles = profiles)
    val locked by rememberUpdatedState(busy)
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        confirmValueChange = { it != SheetValue.Hidden || !locked },
    )
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val trimmed = name.trim()
    val error = when {
        trimmed.any { it.isISOControl() } -> R.string.group_name_invalid
        trimmed.toByteArray().size > 120 -> R.string.group_name_long
        else -> null
    }
    val valid = trimmed.isNotEmpty() && error == null && members.size in 2..3 && available.containsAll(members) &&
        profiles.all { it.tool !in members || validGroupRole(it.role) }
    val tools = (available + room?.members.orEmpty()).distinct()
    if (inviting) {
        GroupInvites(
            sessions = snapshot.sessions.filter { it.tool in available },
            members = members, profiles = profiles, avatars = faces, dismiss = { inviting = false },
        ) { updatedMembers, updatedProfiles ->
            members = updatedMembers
            profiles = updatedProfiles
            inviting = false
        }
        return
    }
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = sheet,
        sheetGesturesEnabled = !busy,
        containerColor = colors.surface,
    ) {
        val focus = LocalFocusManager.current
        val panel = if (target != null || deleting) Modifier.clearAndSetSemantics {} else Modifier
        Column(panel.fillMaxWidth().navigationBarsPadding()) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp).padding(bottom = 18.dp),
            ) {
                Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(if (room == null) R.string.group_new else R.string.group_edit),
                        Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    GroupPortraits(faces, preview)
                }
                Spacer(Modifier.height(16.dp))
                GroupNameField(name, enabled = !busy, error = error) { name = it }
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.group_pick), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurfaceVariant)
                    Text(tr(R.string.group_count, members.size), style = MaterialTheme.typography.labelMedium,
                        color = if (members.size >= 2) colors.primary else colors.onSurfaceVariant)
                }
                Spacer(Modifier.height(10.dp))
                Surface(
                    onClick = {
                        GroupHaptics.tick(view)
                        focus.clearFocus()
                        inviting = true
                    }, enabled = !busy,
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                    color = Color.Transparent, contentColor = colors.primary,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.PersonAdd, null, Modifier.size(24.dp))
                        }
                        Text(tr(R.string.group_invite_existing), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(22.dp))
                    }
                }
                Spacer(Modifier.height(6.dp))
                tools.forEach { tool ->
                    val selected = tool in members
                    val availableNow = tool in available
                    val profile = profiles.firstOrNull { it.tool == tool }
                    fun assign(role: String) {
                        val updated = (profile ?: AgentGroupMember(tool = tool)).copy(role = role)
                        profiles = profiles.filterNot { it.tool == tool } + updated
                    }
                    GroupMemberRow(
                        preview, faces, tool, selected, availableNow,
                        profile = profile, session = profile?.sessionIn(snapshot.sessions),
                        settings = if (!selected) null else ({
                            GroupHaptics.tick(view)
                            focus.clearFocus()
                            target = tool
                        }),
                        onRole = { role ->
                            assign(role)
                            roleTarget = null
                        },
                        onCustomRole = { roleTarget = tool },
                        enabled = !busy && (selected || availableNow && members.size < 3),
                    ) { include ->
                        GroupHaptics.tick(view)
                        focus.clearFocus()
                        members = if (include) members + tool else members - tool
                    }
                    if (selected && (roleTarget == tool || !validGroupRole(profile?.role.orEmpty()))) {
                        RoleField(profile?.role.orEmpty(), enabled = !busy, focus = roleTarget == tool, change = ::assign)
                    }
                    Spacer(Modifier.height(4.dp))
                }
                if (available.size < 2) Text(tr(R.string.group_few), style = MaterialTheme.typography.bodySmall,
                    color = colors.error)
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Info, null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (members.any { tool ->
                            profiles.none { it.tool == tool && it.session_id.isNotBlank() }
                        }) {
                            Text(tr(R.string.group_invite_auto_hint), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                        if (profiles.any { it.tool in members && it.session_id.isNotBlank() }) {
                            Text(tr(R.string.group_member_link_hint), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                        if (room != null) Text(tr(R.string.group_blank), style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                        Text(tr(R.string.group_hint), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
                if (room != null) TextButton({
                    GroupHaptics.heavy(view)
                    deleting = true
                }, enabled = !busy) {
                    Text(tr(R.string.group_delete), color = colors.error)
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            else HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
            if (failed || offline) Text(
                tr(if (failed) R.string.group_failed else R.string.group_offline),
                Modifier.padding(horizontal = 20.dp).padding(top = 8.dp),
                color = colors.error, style = MaterialTheme.typography.bodySmall,
            )
            else if (room?.board?.hasActivePlans() == true) Text(
                tr(R.string.group_pause_plans_hint),
                Modifier.padding(horizontal = 20.dp).padding(top = 8.dp),
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val back = tr(R.string.group_back)
                val shape = RoundedCornerShape(10.dp)
                OutlinedButton({
                    GroupHaptics.tick(view)
                    dismiss()
                }, enabled = !busy, shape = shape,
                    modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = back }) {
                    Text(tr(R.string.group_dismiss))
                }
                Button({
                    GroupHaptics.confirm(view)
                    focus.clearFocus()
                    commit(AgentGroupRequest(action = if (room == null) "create" else "edit",
                        name = trimmed, members = members, group_id = room?.id.orEmpty(),
                        profiles = profiles.filter { it.tool in members }.map { it.copy(role = it.role.trim()) },
                        revision = room?.revision ?: 0L, request_id = createId)) { faces.commit(preview) }
                }, Modifier.weight(1f).heightIn(min = 48.dp), enabled = !busy && valid, shape = shape) {
                    Text(tr(if (room == null) R.string.group_create else R.string.group_save))
                }
            }
        }
    }
    target?.let { tool ->
        MemberSettings(preview, profiles.firstOrNull { it.tool == tool } ?: AgentGroupMember(tool = tool),
            profiles.filter { it.tool in members }, snapshot.sessions, faces, openSession, dismiss = { target = null }) { profile ->
            profiles = profiles.filterNot { it.tool == tool } + profile
            target = null
        }
    }
    faces.MemberEditor(preview, emptySet())
    if (deleting && room != null) AlertDialog(
        containerColor = colors.surface,
        onDismissRequest = { deleting = false }, title = { Text(tr(R.string.group_delete)) },
        text = { Text(tr(R.string.group_remove)) },
        dismissButton = { TextButton({ deleting = false }) { Text(tr(R.string.group_dismiss)) } },
        confirmButton = { TextButton({
            GroupHaptics.heavy(view)
            deleting = false
            commit(AgentGroupRequest(action = "delete", group_id = room.id, revision = room.revision)) {}
        }) { Text(tr(R.string.group_delete), color = colors.error) } },
    )
}

@Composable
private fun GroupNameField(name: String, enabled: Boolean, error: Int?, change: (String) -> Unit) {
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    TextField(
        value = name, onValueChange = change, enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        leadingIcon = { Icon(Icons.Rounded.Forum, null, Modifier.size(20.dp), tint = colors.primary) },
        label = { Text(tr(R.string.group_name)) },
        trailingIcon = if (name.isEmpty()) null else {
            { IconButton({ change("") }, enabled = enabled) {
                Icon(Icons.Rounded.Close, tr(R.string.group_name_clear), Modifier.size(18.dp))
            } }
        },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.surfaceContainerLow, unfocusedContainerColor = colors.surfaceContainerLow,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        ),
        isError = error != null,
        supportingText = if (error == null) null else { { Text(tr(error)) } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
    )
}

@Composable
private fun GroupMemberRow(
    room: AgentGroup,
    avatars: GroupFaces,
    tool: String,
    selected: Boolean,
    available: Boolean,
    profile: AgentGroupMember?,
    session: AgentGroupSession?,
    settings: (() -> Unit)?,
    onRole: (String) -> Unit,
    onCustomRole: () -> Unit,
    enabled: Boolean,
    toggle: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val name = profile?.name?.takeIf { it.isNotBlank() } ?: avatars.name(room, tool)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .toggleable(selected, enabled = enabled, role = Role.Checkbox, onValueChange = toggle)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box {
            avatars.Portrait(room, tool, 48.dp, edit = enabled && selected)
            if (enabled && selected) {
                Surface(Modifier.align(Alignment.BottomEnd), shape = RoundedCornerShape(6.dp),
                    color = colors.primary, contentColor = colors.onPrimary) {
                    Icon(Icons.Rounded.Edit, null, Modifier.padding(3.dp).size(10.dp))
                }
            }
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            // 窄屏或大字下将选择器移至名字下方，避免挤掉会话标题和昵称。
            val stacked = maxWidth < 144.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f
            val picker = @Composable {
                if (settings != null) RolePicker(name, profile?.role.orEmpty(), enabled, onCustomRole, onRole)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall,
                        color = if (selected) colors.onPrimaryContainer else colors.onSurface)
                    if (!available) Text(
                        if (selected) tr(R.string.group_unavailable_member, agentName(tool)) else tr(R.string.group_unavailable),
                        style = MaterialTheme.typography.bodySmall, color = colors.error,
                    )
                    else if (settings != null) {
                        val mode = when {
                            profile?.session_id.isNullOrBlank() -> profile?.model?.takeIf { it.isNotBlank() } ?: tr(R.string.group_member_id_default)
                            session == null -> tr(R.string.group_invite_offline)
                            profile.automatic -> tr(R.string.group_invite_auto)
                            else -> session.title.ifBlank { tr(R.string.group_member_linked) }
                        }
                        val label = agentName(tool).takeIf { it != name }
                        val policy = when {
                            profile?.restrict_tools == true -> if (profile.allowed_tools.isEmpty()) tr(R.string.group_no_tools)
                                else tr(R.string.group_tool_count, profile.allowed_tools.size)
                            profile?.require_approval_mode == true -> tr(R.string.group_approval_only)
                            else -> null
                        }
                        Text(listOfNotNull(policy, mode, label).joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    } else if (name != agentName(tool)) Text(agentName(tool),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    if (stacked) picker()
                }
                if (!stacked) picker()
            }
        }
        if (settings != null) IconButton(settings, enabled = enabled) {
            Icon(Icons.Rounded.Tune, tr(R.string.group_member_settings, agentName(tool)),
                Modifier.size(20.dp), tint = colors.primary)
        }
        Icon(if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            null, modifier = Modifier.size(22.dp), tint = if (selected) colors.primary else colors.outline)
    }
}
