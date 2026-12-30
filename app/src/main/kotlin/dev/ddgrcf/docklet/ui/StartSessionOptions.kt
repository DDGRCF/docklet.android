package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.ui.runtime.QuotaWindowRows
import dev.ddgrcf.docklet.ui.runtime.usageSeverityColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.proto.v1.ToolInfo
import dev.ddgrcf.docklet.proto.v1.Workspace
import dev.ddgrcf.docklet.vm.QuotaInfoUi

@Composable
internal fun SessionOptionRow(
    icon: ImageVector,
    label: String,
    value: String,
    iconColor: Color = MaterialTheme.colorScheme.primary,
    path: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = iconColor)
        Spacer(Modifier.width(10.dp))
        if (value.isBlank()) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = colors.primary)
        } else {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(
                value, Modifier.weight(1f).padding(start = 8.dp, end = 6.dp),
                style = MaterialTheme.typography.bodyMedium, fontSize = 13.sp,
                textAlign = TextAlign.End, maxLines = 1,
                overflow = if (path) TextOverflow.StartEllipsis else TextOverflow.Ellipsis,
                color = if (path) colors.onSurface else colors.onSurfaceVariant,
            )
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
    }
}

@Composable
internal fun SessionWorkspacePicker(
    workspaces: List<Workspace>,
    cwd: String,
    select: (String) -> Unit,
    browse: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        SessionOptionRow(
            icon = FolderIcon,
            label = tr(if (cwd.isBlank()) R.string.docklet_select_or_create_workspace else R.string.docklet_workspace),
            value = cwd,
            path = true,
        ) {
            if (workspaces.isEmpty()) browse() else open = true
        }
        DropdownMenu(
            containerColor = MaterialTheme.colorScheme.surface,
            expanded = open, onDismissRequest = { open = false },
            modifier = Modifier.width(300.dp).heightIn(max = 320.dp), shape = RoundedCornerShape(16.dp),
        ) {
            DropdownMenuItem(
                onClick = { open = false; browse() },
                leadingIcon = { Icon(OpenFolderIcon, null, tint = MaterialTheme.colorScheme.primary) },
                text = { Text(tr(R.string.docklet_browse_folders_or_create_a_workspace), color = MaterialTheme.colorScheme.primary) },
            )
            HairlineDivider()
            for (ws in workspaces) {
                DropdownMenuItem(
                    onClick = { open = false; select(ws.cwd) },
                    text = { Text(ws.cwd, style = MaterialTheme.typography.bodyMedium) },
                    trailingIcon = {
                        if (ws.cwd == cwd) Icon(Icons.Rounded.Check, tr(R.string.docklet_selected), tint = MaterialTheme.colorScheme.primary)
                    },
                )
            }
        }
    }
}

/** 保留最先受限的窗口和余额摘要，其余窗口在详情中完整展示。 */
internal fun pickerQuotaText(installed: Boolean, quota: QuotaInfoUi?): String? {
    if (!installed) return tr(R.string.docklet_not_installed)
    if (quota == null || !quota.hasDetails) return null
    val window = quota.bindingWindow?.let {
        tr(R.string.docklet_remaining_4, it.label.ifBlank { tr(R.string.docklet_quota) }, it.remainingPercent)
    }
    return listOfNotNull(window, quota.summary.trim().takeIf { it.isNotEmpty() }).distinct().joinToString(" · ")
}

@Composable
internal fun AgentToolIcon(tool: String) {
    // 各品牌矢量资源的内边距不同，按图形本身的大小校准。
    val size = when (tool.trim().lowercase()) {
        "codex" -> 25.dp
        "pi" -> 19.dp
        "agy", "antigravity", "claude" -> 21.dp
        else -> 22.dp
    }
    ToolIcon(tool, size, contentDescription = null)
}

@Composable
internal fun StartAgentRow(
    tool: ToolInfo,
    selected: Boolean,
    snapshot: QuotaInfoUi?,
    loading: Boolean,
    onSelect: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val quota = visibleQuota(snapshot.takeIf { tool.installed })
    val detail = pickerQuotaText(tool.installed, quota)
    val label = ToolVisuals.label(tool.name)
    val background = if (selected) colors.primaryContainer else colors.surface
    val neutral = colors.surfaceContainerLow
    var showQuota by remember { mutableStateOf(false) }
    var clipped by remember(detail) { mutableStateOf(false) }
    Surface(
        onClick = onSelect, enabled = tool.installed, color = background,
        shape = RoundedCornerShape(12.dp),
        border = if (selected) BorderStroke(1.dp, colors.primary.copy(alpha = .15f)) else null,
        modifier = Modifier.fillMaxWidth().semantics { this.selected = selected },
    ) {
        Row(
            Modifier.heightIn(min = 52.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(36.dp).background(if (selected) colors.surface else neutral, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                AgentToolIcon(tool.name)
                if (selected) {
                    Icon(
                        Icons.Rounded.Check, null,
                        Modifier.align(Alignment.BottomEnd).offset(x = 5.dp, y = 5.dp)
                            .size(19.dp).background(background, CircleShape).padding(2.dp)
                            .background(colors.primary, CircleShape).padding(1.dp),
                        tint = colors.onPrimary,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (quota != null && quota.plan.isNotBlank()) {
                        Text(
                            quota.planLabel,
                            Modifier.padding(start = 8.dp).widthIn(max = 100.dp)
                                .background(if (selected) colors.surface else neutral, RoundedCornerShape(5.dp))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                            style = MaterialTheme.typography.labelSmall, fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold, color = colors.primary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (detail == null) {
                    QuotaPlaceholder(loading)
                } else if (detail.isNotBlank()) {
                    val used = quota?.bindingWindow?.usedPercent ?: 0
                    Text(
                        detail, Modifier.padding(top = 1.dp), style = MaterialTheme.typography.bodySmall,
                        color = if (used >= 60) usageSeverityColor(used) else colors.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        onTextLayout = { clipped = it.hasVisualOverflow },
                    )
                }
            }
            if (quota != null && (quota.windows.size > 1 || clipped)) {
                val action = if (quota.windows.size > 1 && quota.summary.isBlank()) {
                    tr(R.string.start_quota_more, quota.windows.size - 1)
                } else tr(R.string.start_quota_details)
                val description = tr(R.string.start_quota_title, label)
                TextButton(
                    onClick = { showQuota = true },
                    contentPadding = PaddingValues(start = 6.dp),
                    modifier = Modifier.semantics { contentDescription = description },
                ) {
                    Text(action, style = MaterialTheme.typography.labelMedium)
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(14.dp))
                }
            }
        }
    }
    if (showQuota && quota != null) {
        AgentQuotaSheet(label, quota) { showQuota = false }
    }
}

@Composable
private fun AgentQuotaSheet(label: String, quota: QuotaInfoUi, dismiss: () -> Unit) {
    DockletSheet(onDismissRequest = dismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.start_quota_title, label), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = dismiss) { Icon(Icons.Rounded.Close, tr(R.string.docklet_close)) }
            }
            if (quota.plan.isNotBlank()) Text(quota.planLabel, style = MaterialTheme.typography.labelMedium)
            QuotaWindowRows(quota.windows)
            if (quota.summary.isNotBlank()) Text(quota.summary, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
