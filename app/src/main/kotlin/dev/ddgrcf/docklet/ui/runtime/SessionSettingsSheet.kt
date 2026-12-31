package dev.ddgrcf.docklet.ui.runtime

import dev.ddgrcf.docklet.ui.AgentVersionButton
import dev.ddgrcf.docklet.ui.DockletHaptics
import dev.ddgrcf.docklet.ui.DockletSearchField
import dev.ddgrcf.docklet.ui.DockletSheet
import dev.ddgrcf.docklet.ui.HairlineDivider
import dev.ddgrcf.docklet.ui.QuotaPlaceholder
import dev.ddgrcf.docklet.ui.RefreshIconButton
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import dev.ddgrcf.docklet.vm.AgentDefaultUi
import dev.ddgrcf.docklet.vm.ContextUsageUi
import dev.ddgrcf.docklet.vm.ModelOptionUi
import dev.ddgrcf.docklet.vm.RuntimeModeUi
import dev.ddgrcf.docklet.vm.SessionConfigUi
import dev.ddgrcf.docklet.vm.accessModes

@Composable
private fun AgentDefaultButton(
    config: SessionConfigUi,
    defaultPick: AgentDefaultUi?,
    busy: Boolean,
    onSave: () -> Unit,
    onClear: () -> Unit,
) {
    var confirmClear by remember { mutableStateOf(false) }
    var confirmUpdate by remember { mutableStateOf(false) }
    val view = LocalView.current
    val pick = defaultPick
    val hasDefault = pick != null && pick.model.isNotBlank()
    val matches = pick != null && pick.model.isNotBlank() &&
        config.model.equals(pick.model, ignoreCase = true) &&
        config.thinkingLevel.equals(pick.thinkingLevel, ignoreCase = true)
    val label = when {
        !hasDefault -> tr(R.string.docklet_set_as_default)
        matches -> tr(R.string.docklet_default_2)
        else -> tr(R.string.docklet_update_default)
    }
    IconButton(
        onClick = {
            DockletHaptics.click(view)
            if (!hasDefault) onSave() else if (matches) confirmClear = true else confirmUpdate = true
        },
        enabled = !busy && config.model.isNotBlank(),
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .testTag("settings_sheet_agent_default"),
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
        } else {
            Icon(
                imageVector = if (matches) Icons.Rounded.Star else Icons.Outlined.StarBorder,
                contentDescription = label,
                tint = if (matches) MaterialTheme.colorScheme.primary else androidx.compose.material3.LocalContentColor.current,
            )
        }
    }
    if (confirmUpdate) {
        AlertDialog(
            onDismissRequest = { confirmUpdate = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(tr(R.string.docklet_update_default_2)) },
            text = {
                Text(
                    tr(R.string.docklet_current_n, config.model, config.thinkingLevel.ifBlank { tr(R.string.docklet_reasoning_off) }) +
                        tr(R.string.docklet_default_3, pick?.model.orEmpty(), pick?.thinkingLevel.orEmpty().ifBlank { tr(R.string.docklet_reasoning_off) }),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmUpdate = false
                    onSave()
                }) { Text(tr(R.string.docklet_use_current_settings)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        confirmUpdate = false
                        onClear()
                    }) { Text(tr(R.string.docklet_clear_default)) }
                    TextButton(onClick = { confirmUpdate = false }) { Text(tr(R.string.docklet_back)) }
                }
            },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(tr(R.string.docklet_clear_default_2)) },
            text = { Text(tr(R.string.docklet_new_sessions_will_use_the_agent)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    onClear()
                }) { Text(tr(R.string.docklet_clear_default)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(tr(R.string.docklet_back)) }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SessionSettingsBottomSheet(
    config: SessionConfigUi,
    requestedUsage: String = "",
    defaultPick: AgentDefaultUi? = null,
    defaultBusy: Boolean = false,
    onSaveAgentDefault: () -> Unit = {},
    onClearAgentDefault: () -> Unit = {},
    onSelectModel: (String) -> Unit,
    onSelectThinking: (String) -> Unit,
    onSelectRuntimeMode: (RuntimeModeUi) -> Unit,
    accessTool: String = "",
    changingAccess: Boolean = false,
    accessBlocked: Boolean = false,
    onCompactContext: (() -> Unit)? = null,
    isCompacting: Boolean = false,
    onRefreshUsage: (() -> Unit)? = null,
    refreshingUsage: Boolean = false,
    onTakeOverAsRpc: (() -> Unit)? = null,
    onOpenTerminalModelPicker: (() -> Unit)? = null,
    terminalMode: Boolean = false,
    maintenance: dev.ddgrcf.docklet.vm.AgentMaintenanceUi? = null,
    onCheckVersion: () -> Unit = {},
    onInstallVersion: (String) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val hasQuota = config.quota?.hasDetails == true
    val compact = onCompactContext?.takeIf { config.supportsCompact }
    val compaction = config.compaction?.takeIf { it.auto_count > 0 || it.manual_count > 0 }
    // 部分 Agent 可以转交压缩指令，但没有提供上下文窗口大小。
    val usage = config.contextUsage ?: if (compact != null || compaction != null) ContextUsageUi() else null
    val showUsageCard = usage != null || hasQuota
    fun isModelSelected(m: ModelOptionUi): Boolean =
        m.id == config.model || (config.model.isBlank() && m.current)

    val filteredModels = remember(config.availableModels, config.model, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            val selected = config.availableModels.filter(::isModelSelected)
            val rest = config.availableModels.filterNot(::isModelSelected)
            selected + rest
        } else {
            config.availableModels
                .withIndex()
                .filter { (_, m) ->
                    m.id.lowercase().contains(q) ||
                        m.name.lowercase().contains(q) ||
                        m.provider.lowercase().contains(q)
                }
                .sortedWith(
                    compareBy<IndexedValue<ModelOptionUi>>(
                        { (_, m) ->
                            val id = m.id.lowercase()
                            val name = m.name.lowercase()
                            val provider = m.provider.lowercase()
                            when {
                                name == q || id == q -> 0
                                name.startsWith(q) || id.startsWith(q) -> 1
                                provider.startsWith(q) -> 2
                                else -> 3
                            }
                        },
                        { (_, m) -> if (isModelSelected(m)) 0 else 1 },
                        { (idx, _) -> idx },
                    ),
                )
                .map { it.value }
        }
    }
    val thinkingLevels = remember(config.availableThinkingLevels, config.model, config.availableModels) {
        resolveActiveThinkingLevels(config)
    }
    val runtimeModes = remember(config.supportedRuntimeModes, accessTool) {
        config.accessModes(accessTool)
    }
    val codex = accessTool.equals("codex", ignoreCase = true)
    val canChange = !terminalMode && !accessBlocked && !config.isRunning && !isCompacting && !changingAccess
    var confirmFull by remember(config.sessionId, config.runtimeMode, canChange, runtimeModes) { mutableStateOf(false) }
    if (confirmFull && canChange && RuntimeModeUi.FULL_ACCESS in runtimeModes) {
        AlertDialog(
            onDismissRequest = { confirmFull = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(tr(R.string.docklet_allow_full_access)) },
            text = {
                Text(if (codex) tr(R.string.docklet_starting_with_the_next_input_codex)
                    else tr(R.string.docklet_starting_with_the_next_input_claude))
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmFull = false
                    onSelectRuntimeMode(RuntimeModeUi.FULL_ACCESS)
                }) { Text(tr(R.string.docklet_allow_full_access_2)) }
            },
            dismissButton = { TextButton(onClick = { confirmFull = false }) { Text(tr(R.string.docklet_cancel)) } },
        )
    }

    DockletSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr(R.string.docklet_model_and_reasoning_controls),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (!config.cachedModelOptions &&
                    (config.model.isNotBlank() || config.availableModels.isNotEmpty() || thinkingLevels.isNotEmpty())
                ) {
                    AgentDefaultButton(
                        config = config,
                        defaultPick = defaultPick,
                        busy = defaultBusy,
                        onSave = onSaveAgentDefault,
                        onClear = onClearAgentDefault,
                    )
                }
                if (maintenance != null) {
                    AgentVersionButton(maintenance, onCheckVersion, onInstallVersion)
                }
                if (!showUsageCard && onRefreshUsage != null) {
                    RefreshIconButton(
                        refreshing = refreshingUsage,
                        contentDescription = tr(if (refreshingUsage) R.string.docklet_refreshing_quota_and_usage else R.string.docklet_refresh_quota_and_usage),
                        onClick = onRefreshUsage,
                        modifier = Modifier.testTag("settings_refresh_usage_button"),
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = tr(R.string.docklet_close_settings))
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .testTag("session_settings_sheet"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (requestedUsage == "quota" && !hasQuota) {
                    item(key = "missing-quota") {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(tr(R.string.docklet_remaining_quota), style = MaterialTheme.typography.labelLarge)
                            QuotaPlaceholder(loading = refreshingUsage)
                        }
                    }
                } else if (requestedUsage == "context" && config.contextUsage == null) {
                    item(key = "missing-usage") {
                        Text(
                            text = if (refreshingUsage) tr(R.string.docklet_refreshing_usage) else tr(R.string.docklet_context_usage_unavailable),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (showUsageCard) {
                    item(key = "usage-and-quota") {
                        SessionUsageSection(
                            usage = usage,
                            compaction = compaction,
                            quota = config.quota,
                            isRunning = config.isRunning,
                            isCompacting = isCompacting,
                            refreshingUsage = refreshingUsage,
                            onCompactContext = compact,
                            onRefreshUsage = onRefreshUsage,
                        )
                    }
                }
                if (thinkingLevels.isNotEmpty()) {
                    item(key = "thinking-${config.model}") {
                        ThinkingEffortSlider(
                            levels = thinkingLevels,
                            selectedLevel = config.thinkingLevel,
                            onSelectLevel = onSelectThinking,
                        )
                    }
                }

            if (config.availableModels.isNotEmpty()) {
                item(key = "models-search") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (config.cachedModelOptions) tr(R.string.docklet_cached_models)
                                else tr(R.string.docklet_choose_model, filteredModels.size),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        DockletSearchField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = tr(R.string.docklet_search_models_or_providers),
                            clearContentDescription = tr(R.string.docklet_clear_search),
                            fieldTestTag = "settings_sheet_model_search",
                        )
                    }
                }
                if (filteredModels.isEmpty()) {
                    item(key = "models-empty") {
                        Text(
                            text = tr(R.string.docklet_no_matching_models),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                } else {
                    itemsIndexed(filteredModels, key = { _, m -> "model-${m.id}" }) { idx, m ->
                        val isSelected = isModelSelected(m)
                        val rowInteraction = remember(m.id) { MutableInteractionSource() }
                        val rowPressed by rowInteraction.collectIsPressedAsState()
                        val rowScale by animateFloatAsState(
                            targetValue = if (rowPressed) 0.985f else 1f,
                            animationSpec = spring(stiffness = Spring.StiffnessHigh),
                            label = "modelRowScale_${m.id}",
                        )
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                onClick = {
                                    DockletHaptics.click(view)
                                    onSelectModel(m.id)
                                },
                                enabled = !config.cachedModelOptions,
                                interactionSource = rowInteraction,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .graphicsLayer {
                                        scaleX = rowScale
                                        scaleY = rowScale
                                    }
                                    .testTag("settings_sheet_model_item"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    Color.Transparent
                                },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = m.name.ifBlank { m.id },
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            ),
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (m.provider.isNotBlank() || m.id != m.name) {
                                            Text(
                                                text = listOf(m.provider, m.id).filter { it.isNotBlank() }.joinToString(" · "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = tr(R.string.docklet_current_model),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                            if (idx < filteredModels.lastIndex) {
                                HairlineDivider()
                            }
                        }
                    }
                }
            } else {
                item(key = "models-summary") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.5.dp, DockletThemeExtras.colors.hairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(if (terminalMode) "settings_sheet_terminal_model_card" else "settings_sheet_chat_model_card"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val modelTitle = when {
                                config.model.isNotBlank() && config.thinkingLevel.isNotBlank() ->
                                    "${config.model} · ${config.thinkingLevel}"
                                config.model.isNotBlank() -> config.model
                                terminalMode -> tr(R.string.docklet_terminal_mode_active)
                                refreshingUsage -> tr(R.string.docklet_loading)
                                else -> tr(R.string.docklet_model_information_unavailable)
                            }
                            Text(
                                text = modelTitle,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (terminalMode) Text(
                                text = tr(R.string.docklet_switch_to_streaming_mode_or_run),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (terminalMode && (onTakeOverAsRpc != null || onOpenTerminalModelPicker != null)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (onTakeOverAsRpc != null) {
                                        Button(
                                            onClick = {
                                                DockletHaptics.confirm(view)
                                                onTakeOverAsRpc()
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("settings_sheet_switch_rpc_btn"),
                                        ) {
                                            Text(tr(R.string.docklet_switch_to_streaming), textAlign = TextAlign.Center)
                                        }
                                    }
                                    if (onOpenTerminalModelPicker != null) {
                                        OutlinedButton(
                                            onClick = {
                                                DockletHaptics.click(view)
                                                onOpenTerminalModelPicker()
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("settings_sheet_terminal_model_btn"),
                                        ) {
                                            Text(tr(R.string.docklet_terminal_model), textAlign = TextAlign.Center)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (!terminalMode && runtimeModes.isEmpty()) {
                item(key = "managed-access") {
                    val label = if (accessTool.equals("omp", true)) {
                        when (config.runtimeMode) {
                            RuntimeModeUi.FULL_ACCESS -> tr(R.string.docklet_omp_startup_permissions_full_access)
                            RuntimeModeUi.AUTO_ACCEPT_EDITS -> tr(R.string.docklet_omp_startup_permissions_allow_writes)
                            RuntimeModeUi.APPROVAL_REQUIRED -> tr(R.string.docklet_omp_startup_permissions_ask_and_remember)
                            else -> tr(R.string.docklet_permissions_managed_by_omp)
                        }
                    } else tr(R.string.docklet_permissions_managed_by_agent)
                    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (!terminalMode && runtimeModes.isNotEmpty()) {
            item(key = "modes-header") {
                Row(
                    modifier = Modifier.testTag("settings_sheet_modes"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = when {
                            changingAccess -> tr(R.string.docklet_confirming_permissions)
                            !canChange -> tr(R.string.docklet_permissions_can_change_after_the_current)
                            config.runtimeMode == RuntimeModeUi.UNSPECIFIED -> tr(R.string.docklet_permissions_current_policy_not_matched)
                            else -> tr(R.string.docklet_permissions_effective_on_next_input)
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            itemsIndexed(runtimeModes, key = { _, m -> "mode-${m.name}" }) { idx, mode ->
                val isSelected = config.runtimeMode == mode
                val modeInteraction = remember(mode.name) { MutableInteractionSource() }
                val modePressed by modeInteraction.collectIsPressedAsState()
                val modeScale by animateFloatAsState(
                    targetValue = if (modePressed) 0.985f else 1f,
                    animationSpec = spring(stiffness = Spring.StiffnessHigh),
                    label = "modeRowScale_${mode.name}",
                )
                Column(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        onClick = {
                            DockletHaptics.click(view)
                            if (mode == RuntimeModeUi.FULL_ACCESS) confirmFull = true
                            else onSelectRuntimeMode(mode)
                        },
                        enabled = canChange && !isSelected,
                        interactionSource = modeInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .graphicsLayer {
                                scaleX = modeScale
                                scaleY = modeScale
                            },
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            Color.Transparent
                        },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        codex && mode == RuntimeModeUi.APPROVAL_REQUIRED -> tr(R.string.docklet_read_only_approval)
                                        codex && mode == RuntimeModeUi.AUTO -> tr(R.string.docklet_workspace_write)
                                        else -> mode.label
                                    },
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = when {
                                        codex && mode == RuntimeModeUi.APPROVAL_REQUIRED -> tr(R.string.docklet_read_only_by_default_writes_require)
                                        codex && mode == RuntimeModeUi.AUTO -> tr(R.string.docklet_allow_workspace_writes_operations_outside_it)
                                        else -> mode.description
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = tr(R.string.docklet_selected_mode),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    if (idx < runtimeModes.lastIndex) {
                        HairlineDivider()
                    }
                }
            }
            }
            }
        }
    }
}
