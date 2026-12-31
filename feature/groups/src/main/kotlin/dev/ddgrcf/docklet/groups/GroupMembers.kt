package dev.ddgrcf.docklet.groups

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.proto.v1.AgentGroup
import dev.ddgrcf.docklet.proto.v1.AgentGroupMember
import dev.ddgrcf.docklet.proto.v1.AgentGroupName
import dev.ddgrcf.docklet.proto.v1.AgentGroupSession

internal fun AgentGroup.memberName(avatars: GroupFaces, tool: String) =
    profiles.firstOrNull { it.tool == tool }?.name?.takeIf(String::isNotBlank) ?: avatars.name(this, tool)

/** 只传这个群实际显示的名字。头像、简介、原会话标题和其他本机联系人都不进名单。 */
internal fun AgentGroup.displayNames(avatars: GroupFaces): List<AgentGroupName> = members.mapNotNull { tool ->
    val name = memberName(avatars, tool).trim()
    if (name.isEmpty() || name.equals(tool, true) || name.toByteArray().size > 96 || name.any { it.isISOControl() }) null
    else AgentGroupName(tool = tool, name = name)
}

/** 仅供界面的显式 @ 链接和选人使用。重名不猜，普通语句的称呼和分工交给模型。 */
internal fun uniqueMentionNames(names: Map<String, String>): Map<String, String> = buildMap {
    for ((tool, name) in names) {
        if (name.isBlank() || name.lowercase() in names || names.values.count { it.equals(name, true) } != 1) continue
        put(name, tool)
    }
}

internal fun AgentGroup.mentionAliases(avatars: GroupFaces) =
    uniqueMentionNames(members.associateWith { memberName(avatars, it) })

internal fun AgentGroupMember.matches(session: AgentGroupSession) =
    session_id.isNotBlank() && conversation_id.isNotBlank() && !conversation_id.startsWith("_pending_") &&
        session.tool == tool && session.session_id == session_id && session.conversation_id == conversation_id

internal fun AgentGroupMember.sessionIn(sessions: List<AgentGroupSession>) = sessions.firstOrNull { matches(it) }

internal fun AgentGroupMember.link(session: AgentGroupSession) =
    copy(session_id = session.session_id, conversation_id = session.conversation_id, automatic = false, model = "")

internal fun AgentGroupMember.unlink() = copy(session_id = "", conversation_id = "", automatic = false)

@Composable
internal fun sessionState(state: String) = tr(when (state) {
    "approval" -> R.string.group_member_permission
    "input" -> R.string.group_member_question
    "working" -> R.string.group_member_running
    else -> R.string.group_member_idle
})

@Composable
internal fun memberError(error: String) = tr(when (error) {
    "member_unavailable" -> R.string.group_member_unavailable
    "profile_rejected" -> R.string.group_profile_rejected
    "session_start" -> R.string.group_start_error
    "session_workspace" -> R.string.group_workspace_error
    "session_model" -> R.string.group_model_error
    "session_missing" -> R.string.group_member_missing
    "session_busy" -> R.string.group_member_busy
    "session_changed" -> R.string.group_member_changed
    "tool_policy" -> R.string.group_tool_policy_error
    "tool_scope" -> R.string.group_tool_scope_error
    "session_timeout" -> R.string.group_member_timeout
    "session_input", "session_incomplete" -> R.string.group_member_failed
    "history_invalid", "history_repeated", "history_limit" -> R.string.group_history_error
    "input_limit" -> R.string.group_member_input_limit
    "timeout" -> R.string.group_timeout
    else -> R.string.group_error
})

private val modelId = Regex("[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}")
private val alias = Regex("""[\p{L}\p{N}_-]*""")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MemberSettings(
    room: AgentGroup,
    original: AgentGroupMember,
    profiles: List<AgentGroupMember>,
    sessions: List<AgentGroupSession>,
    avatars: GroupFaces,
    openSession: (AgentGroupSession) -> Unit,
    dismiss: () -> Unit,
    apply: (AgentGroupMember) -> Unit,
) {
    val tool = original.tool
    var profile by remember(original) { mutableStateOf(original) }
    var policy by remember(original) { mutableStateOf(ToolPolicyDraft(original)) }
    val updated = remember(profile, policy) { policy.applyTo(profile) }
    val preview = room.copy(profiles = room.profiles.filterNot { it.tool == tool } + profile)
    val linked = profile.session_id.isNotEmpty()
    val candidates = sessions.filter { it.tool == tool }
    val session = profile.sessionIn(candidates)
    val models = candidates.flatMap { it.models + it.model }.filter { modelId.matches(it) }.distinct()
    val name = profile.name.trim()
    val validName = alias.matches(name) && name.toByteArray().size <= 48 &&
        (name.isBlank() || (profiles.none { it.tool != tool && it.name.equals(name, true) } &&
            (name.equals(tool, true) || name.lowercase() !in listOf("human", "pi", "codex", "claude"))))
    val validRole = validGroupRole(profile.role)
    val validModel = linked || profile.model.isBlank() || modelId.matches(profile.model.trim())
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val shape = RoundedCornerShape(12.dp)
    val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = sheet, containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    avatars.Portrait(preview, tool, 48.dp)
                    Column {
                        Text(agentName(tool), style = MaterialTheme.typography.titleLarge)
                        Text(tr(R.string.group_member_title), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
                OutlinedTextField(profile.name, { profile = profile.copy(name = it) }, Modifier.fillMaxWidth(),
                    singleLine = true, shape = shape, label = { Text(tr(R.string.group_member_name)) },
                    placeholder = { Text(avatars.name(preview, tool)) }, isError = !validName)
                if (!validName) Text(tr(R.string.group_member_alias_error), color = colors.error, style = MaterialTheme.typography.bodySmall)
                RoleField(profile.role) { profile = profile.copy(role = it) }
                if (validRole) Text(tr(R.string.group_member_assign_hint, agentName(tool)),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                if (!linked) {
                    OutlinedTextField(profile.model, { profile = profile.copy(model = it) }, Modifier.fillMaxWidth(),
                        singleLine = true, shape = shape, label = { Text(tr(R.string.group_member_model)) },
                        placeholder = { Text(tr(R.string.group_member_model_default)) }, isError = !validModel)
                    if (models.isNotEmpty() || profile.model.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (listOf("") + models).forEach { id ->
                                FilterChip(selected = profile.model == id, onClick = {
                                    GroupHaptics.tick(view)
                                    profile = profile.copy(model = id)
                                },
                                    label = { Text(id.ifEmpty { tr(R.string.group_member_id_default) }) })
                            }
                        }
                    }
                    Text(tr(if (validModel) R.string.group_member_model_hint else R.string.group_member_model_error),
                        style = MaterialTheme.typography.bodySmall, color = if (validModel) colors.onSurfaceVariant else colors.error)
                }
                ToolPolicyField(tool, policy, updated != null) { policy = it }
                HorizontalDivider(thickness = 0.5.dp)
                Text(tr(if (linked) R.string.group_member_linked else R.string.group_member_link),
                    style = MaterialTheme.typography.titleSmall)
                if (linked) {
                    if (session == null) Text(tr(R.string.group_member_missing), color = colors.error)
                    else {
                        SessionChoice(session, avatars, tr(R.string.group_member_enter)) { openSession(session) }
                        Text(tr(R.string.group_member_bound_hint), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton({
                        GroupHaptics.tick(view)
                        profile = profile.unlink().copy(model = original.model)
                    }) {
                        Text(tr(R.string.group_member_unlink))
                    }
                } else if (candidates.isEmpty()) {
                    Text(tr(R.string.group_member_no_session), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                } else {
                    Text(tr(R.string.group_member_link_hint), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    candidates.forEach { item ->
                        SessionChoice(item, avatars, tr(R.string.group_member_link_to, item.title.ifEmpty { agentName(tool) })) {
                            profile = profile.link(item)
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp)
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton({
                    GroupHaptics.tick(view)
                    dismiss()
                }, shape = shape, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr(R.string.group_dismiss)) }
                Button({
                    val member = updated ?: return@Button
                    GroupHaptics.confirm(view)
                    apply(member.copy(name = name, role = member.role.trim(), model = if (linked && !member.automatic) "" else member.model.trim()))
                },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = shape,
                    enabled = validName && validRole && validModel && updated != null) {
                    Text(tr(R.string.group_member_apply))
                }
            }
        }
    }
}

@Composable
internal fun SessionChoice(
    session: AgentGroupSession,
    avatars: GroupFaces,
    action: String? = null,
    selected: Boolean? = null,
    select: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val interaction = if (selected == null) Modifier.clickable(onClickLabel = action) {
        GroupHaptics.click(view)
        select()
    } else Modifier.toggleable(value = selected, role = Role.Checkbox) {
        GroupHaptics.tick(view)
        select()
    }
    Surface(shape = RoundedCornerShape(12.dp),
        color = if (selected == true) colors.primaryContainer else Color.Transparent) {
        Row(Modifier.fillMaxWidth().then(interaction).padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            avatars.SessionPortrait(session, 40.dp)
            Column(Modifier.weight(1f)) {
                Text(session.title.ifBlank { agentName(session.tool) }, style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(agentName(session.tool), sessionState(session.state), session.model)
                    .filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (session.cwd.isNotBlank()) Text(session.cwd, style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.StartEllipsis)
            }
            if (selected == null) Icon(Icons.Rounded.ChevronRight, action, Modifier.size(20.dp))
            else Icon(if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                null, modifier = Modifier.size(22.dp), tint = if (selected) colors.primary else colors.outline)
        }
    }
}
