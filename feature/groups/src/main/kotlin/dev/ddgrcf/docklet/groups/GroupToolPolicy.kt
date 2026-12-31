package dev.ddgrcf.docklet.groups

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.proto.v1.AgentGroupMember

private val toolName = Regex("[A-Za-z0-9_][A-Za-z0-9_.:-]{0,95}")

internal data class ToolPolicyDraft(val enabled: Boolean, val names: String) {
    constructor(member: AgentGroupMember) : this(
        if (member.tool == "pi") member.restrict_tools else member.require_approval_mode,
        member.allowed_tools.joinToString(", "),
    )

    fun applyTo(member: AgentGroupMember): AgentGroupMember? {
        val restrict = enabled && member.tool == "pi"
        // 开启限制且名单为空表示不允许任何工具，输入错误时不能退回默认权限。
        val tools = if (restrict && names.isNotBlank()) {
            names.trim().split(',', '，', '\n', limit = 33).map { it.trim() }
        } else emptyList()
        if (tools.size > 32 || tools.any { !toolName.matches(it) } || tools.distinct().size != tools.size) return null
        return member.copy(
            restrict_tools = restrict,
            allowed_tools = tools,
            require_approval_mode = enabled && (member.tool == "codex" || member.tool == "claude"),
        )
    }
}

@Composable
internal fun ToolPolicyField(tool: String, draft: ToolPolicyDraft, valid: Boolean, change: (ToolPolicyDraft) -> Unit) {
    val pi = tool == "pi"
    if (!pi && tool != "codex" && tool != "claude") return
    val view = LocalView.current
    Row(Modifier.fillMaxWidth().toggleable(draft.enabled, role = Role.Switch) {
        GroupHaptics.tick(view)
        change(draft.copy(enabled = it))
    }, verticalAlignment = Alignment.CenterVertically) {
        Text(tr(if (pi) R.string.group_restrict_tools else R.string.group_approval_only),
            Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Switch(checked = draft.enabled, onCheckedChange = null)
    }
    Text(tr(if (pi) R.string.group_restrict_tools_hint else R.string.group_approval_only_hint),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (pi && draft.enabled) {
        OutlinedTextField(draft.names, { change(draft.copy(names = it)) }, Modifier.fillMaxWidth(),
            label = { Text(tr(R.string.group_tool_names)) }, shape = RoundedCornerShape(12.dp),
            maxLines = 4, isError = !valid, supportingText = {
                Text(tr(if (valid) R.string.group_tool_names_hint else R.string.group_tool_names_error))
            })
    }
}
