package dev.ddgrcf.docklet.ui

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import dev.ddgrcf.docklet.decision.*
import dev.ddgrcf.docklet.i18n.tr

@Composable
internal fun decisionSummary(): String {
    val model = DecisionModel.get(LocalContext.current)
    val state by model.state.collectAsStateWithLifecycle()
    return tr(when {
        !model.engineAvailable -> R.string.decision_intro
        state.enabled && state.powerPaused -> R.string.decision_power_paused
        state.enabled -> R.string.decision_on
        state.installed -> R.string.decision_off
        else -> R.string.decision_intro
    })
}

@Composable
internal fun DecisionSettingsPage(engineAvailableOverride: Boolean? = null) {
    val context = LocalContext.current
    val model = DecisionModel.get(context)
    val engineAvailable = engineAvailableOverride ?: model.engineAvailable
    if (!engineAvailable) {
        // Keep the installer and its download scope alive when it scrolls offscreen.
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 32.dp)) {
            SettingsSectionTitle(tr(R.string.decision_engine_section), isFirst = true)
            SettingsGroupCard { EngineInstaller(NativeEngine.LITERT) }
        }
        return
    }
    val release = decisionRelease
    val state by model.state.collectAsStateWithLifecycle()
    val manager = remember(context) { WorkManager.getInstance(context) }
    val jobs by remember(manager) {
        manager.getWorkInfosForUniqueWorkFlow(DecisionTransfer.NAME)
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val work = jobs.firstOrNull { !it.state.isFinished } ?: jobs.firstOrNull()
    val transferring = work != null && !work.state.isFinished
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) DecisionTransfer.start(manager, uri)
    }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var downloading by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(false) }
    if (downloading) DecisionDownloadSheet(
        dismiss = { downloading = false },
        install = { url ->
            downloading = false
            DecisionTransfer.start(manager, url = url)
        },
    )
    if (details) DockletSheet(onDismissRequest = { details = false }) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Memory, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(tr(R.string.decision_name), style = MaterialTheme.typography.titleLarge)
            }
            Text(tr(R.string.decision_details), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val extras = DockletThemeExtras.colors
            Surface(color = extras.codeBg, shape = SettingsTokens.ControlShape) {
                Text("SHA-256\n${release.sha256}", Modifier.fillMaxWidth().padding(12.dp),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = extras.codeText)
            }
            if (state.loaded) SettingsButton(SettingsAction.Secondary, onClick = model::unload,
                modifier = Modifier.fillMaxWidth()) { Text(tr(R.string.decision_unload)) }
            if (state.hasFiles && !transferring) SettingsButton(SettingsAction.Destructive,
                onClick = { details = false; deleting = true }, modifier = Modifier.fillMaxWidth()) {
                Text(tr(R.string.decision_delete))
            }
        }
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(tr(R.string.decision_delete_title)) },
        text = { Text(tr(R.string.decision_delete_note)) },
        confirmButton = {
            SettingsButton(SettingsAction.Destructive, onClick = { deleting = false; model.delete() }) {
                Text(tr(R.string.decision_delete))
            }
        },
        dismissButton = {
            SettingsButton(SettingsAction.Quiet, onClick = { deleting = false }) { Text(tr(R.string.docklet_cancel)) }
        },
    )

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 32.dp)) {
        SettingsSectionTitle(tr(R.string.decision_general), isFirst = true)
        SettingsGroupCard {
            SettingsSwitchRow(
                icon = Icons.Rounded.Pets,
                title = tr(R.string.decision_switch),
                subtitle = tr(R.string.decision_privacy),
                checked = state.enabled,
                enabled = state.installed,
                onCheckedChange = model::enable,
            )
        }
        SettingsSectionTitle(tr(R.string.decision_backend))
        SettingsGroupCard {
            Column(Modifier.padding(SettingsTokens.CardContentPadding),
                verticalArrangement = Arrangement.spacedBy(SettingsTokens.ActionRowSpacing)) {
                val view = LocalView.current
                SheetTabs {
                    DecisionBackend.entries.forEach { option ->
                        val label = if (option == DecisionBackend.AUTO) tr(R.string.docklet_automatic) else option.name
                        SheetTab(label, state.backend == option) {
                            DockletHaptics.tick(view)
                            model.selectBackend(option)
                        }
                    }
                }
                Text(tr(when (state.backend) {
                    DecisionBackend.AUTO -> if (state.gpuUnavailable) R.string.decision_fallback else R.string.decision_auto
                    DecisionBackend.CPU -> R.string.decision_cpu
                    DecisionBackend.GPU -> R.string.decision_gpu
                }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        SettingsSectionTitle(tr(R.string.decision_model))
        SettingsGroupCard {
            SettingsNavigationRow(
                icon = Icons.Rounded.Memory,
                title = tr(R.string.decision_name),
                subtitle = tr(R.string.decision_source, formatByteSize(release.bytes)),
                trailingIcon = Icons.Rounded.Info,
                trailingBadge = if (state.installed) tr(R.string.docklet_downloaded) else null,
                trailingBadgeColor = DockletThemeExtras.colors.success,
                onClick = { details = true },
            )
            if (transferring) {
                SettingsRowDivider()
                TransferProgressRow(
                    bytes = work.progress.getLong("bytes", state.partial),
                    total = release.bytes,
                    title = tr(when {
                        work.progress.getBoolean("verify", false) -> R.string.decision_verifying
                        work.state == WorkInfo.State.ENQUEUED -> R.string.decision_waiting
                        else -> R.string.decision_progress
                    }),
                    onCancel = { manager.cancelUniqueWork(DecisionTransfer.NAME) },
                    modifier = Modifier.padding(SettingsTokens.CardContentPadding),
                )
            } else if (state.ready) {
                SettingsRowDivider()
                Column(Modifier.padding(SettingsTokens.CardContentPadding),
                    verticalArrangement = Arrangement.spacedBy(SettingsTokens.ActionRowSpacing)) {
                    if (state.installed) {
                        DecisionActions(
                            first = tr(R.string.decision_test), firstIcon = Icons.Rounded.Speed,
                            onFirst = model::benchmark, firstEnabled = !state.busy,
                            second = tr(R.string.decision_manage), secondIcon = Icons.Rounded.Tune,
                            onSecond = { details = true },
                        )
                    } else {
                        if (work?.state == WorkInfo.State.FAILED) {
                            ErrorBanner(tr(if (work.outputData.getBoolean("invalid", false))
                                R.string.decision_invalid else R.string.decision_transfer_failed))
                        }
                        if (state.partial > 0) Text(tr(R.string.decision_resume, formatByteSize(state.partial)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        DecisionActions(
                            first = tr(R.string.decision_download), firstIcon = Icons.Rounded.CloudDownload,
                            onFirst = { downloading = true }, primary = true,
                            second = tr(R.string.decision_import), secondIcon = Icons.Rounded.FileOpen,
                            onSecond = {
                                try {
                                    picker.launch(arrayOf("*/*"))
                                } catch (_: ActivityNotFoundException) {
                                    Toast.makeText(context, tr(R.string.decision_no_picker), Toast.LENGTH_LONG).show()
                                }
                            },
                        )
                    }
                }
            }
        }
        if (state.installed) {
            SettingsSectionTitle(tr(R.string.decision_runtime))
            SettingsGroupCard {
                if (state.failed) {
                    ErrorBanner(tr(if (state.backend == DecisionBackend.GPU) R.string.decision_gpu_failed
                        else R.string.decision_failed), modifier = Modifier.padding(SettingsTokens.CardContentPadding))
                } else {
                    Column(Modifier.padding(SettingsTokens.CardContentPadding), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val status = tr(when {
                            state.busy -> R.string.decision_running
                            state.enabled && state.powerPaused -> R.string.decision_power_paused
                            state.loaded -> R.string.decision_loaded
                            else -> R.string.decision_ready
                        })
                        Text(state.active?.let { "$status · ${it.name}" } ?: status,
                            style = MaterialTheme.typography.bodyLarge)
                        state.loadMs?.let {
                            Text(tr(R.string.decision_last_load, it), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        state.elapsedMs?.let {
                            Text(tr(R.string.decision_elapsed, it), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        SettingsSectionTitle(tr(R.string.decision_resources))
        SettingsGroupCard {
            SettingsSwitchRow(
                title = tr(R.string.decision_power),
                subtitle = tr(R.string.decision_power_hint),
                checked = state.pauseLowBattery,
                enabled = state.ready,
                onCheckedChange = model::setPauseLowBattery,
            )
            SettingsRowDivider()
            Column(Modifier.padding(SettingsTokens.CardContentPadding),
                verticalArrangement = Arrangement.spacedBy(SettingsTokens.ActionRowSpacing)) {
                Text(tr(R.string.decision_idle), style = MaterialTheme.typography.bodyLarge)
                val view = LocalView.current
                SheetTabs {
                    for (sec in listOf(0, 60, 120, 300)) {
                        val label = if (sec == 0) tr(R.string.decision_immediate)
                            else tr(R.string.decision_minutes, sec / 60)
                        SheetTab(label, state.idleUnloadSec == sec) {
                            DockletHaptics.tick(view)
                            model.setIdleUnloadSec(sec)
                        }
                    }
                }
                Text(tr(R.string.decision_idle_hint), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun DecisionActions(
    first: String, firstIcon: ImageVector, onFirst: () -> Unit,
    second: String, secondIcon: ImageVector, onSecond: () -> Unit,
    primary: Boolean = false, firstEnabled: Boolean = true,
) {
    val gap = SettingsTokens.ActionRowSpacing
    val view = LocalView.current
    @Composable fun action(modifier: Modifier, leading: Boolean) {
        SettingsButton(
            action = if (leading && primary) SettingsAction.Primary else SettingsAction.Secondary,
            enabled = !leading || firstEnabled,
            onClick = {
                DockletHaptics.tick(view)
                if (leading) onFirst() else onSecond()
            },
            modifier = modifier,
        ) {
            Icon(if (leading) firstIcon else secondIcon, null, Modifier.size(SettingsTokens.ButtonIconSize))
            Spacer(Modifier.width(6.dp))
            Text(if (leading) first else second, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 248.dp * LocalDensity.current.fontScale) {
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                action(Modifier.fillMaxWidth(), true)
                action(Modifier.fillMaxWidth(), false)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                action(Modifier.weight(1f), true)
                action(Modifier.weight(1f), false)
            }
        }
    }
}

@Composable
internal fun DecisionDownloadSheet(dismiss: () -> Unit, install: (String) -> Unit) {
    val view = LocalView.current
    val colors = MaterialTheme.colorScheme
    var source by rememberSaveable { mutableStateOf(DownloadSource.Official) }
    var custom by rememberSaveable { mutableStateOf<String?>(null) }
    val address = when (source) {
        DownloadSource.Official -> decisionRelease.url
        DownloadSource.Mirror -> decisionRelease.mirror
        DownloadSource.Custom -> custom.orEmpty().trim()
    }
    val valid = DecisionTransfer.validUrl(address)
    fun select(next: DownloadSource) {
        DockletHaptics.tick(view)
        if (next == DownloadSource.Custom && custom == null) custom = address
        source = next
    }

    DockletSheet(onDismissRequest = dismiss) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding()) {
            Column(
                Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLow) {
                        Icon(Icons.Rounded.CloudDownload, null, Modifier.padding(10.dp), tint = colors.primary)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(tr(R.string.decision_install), style = MaterialTheme.typography.titleMedium)
                        Text(tr(R.string.decision_source, formatByteSize(decisionRelease.bytes)),
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
                SheetTabs {
                    SheetTab(tr(R.string.decision_official), source == DownloadSource.Official) {
                        select(DownloadSource.Official)
                    }
                    SheetTab("HF-Mirror", source == DownloadSource.Mirror) { select(DownloadSource.Mirror) }
                    SheetTab(tr(R.string.decision_custom), source == DownloadSource.Custom) {
                        select(DownloadSource.Custom)
                    }
                }
                if (source == DownloadSource.Custom) {
                    OutlinedTextField(
                        value = custom.orEmpty(), onValueChange = { custom = it },
                        label = { Text(tr(R.string.decision_address)) },
                        textStyle = MaterialTheme.typography.bodySmall,
                        maxLines = 5, shape = SettingsTokens.CardShape,
                        isError = !valid,
                        supportingText = { Text(tr(R.string.decision_url_note)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(tr(R.string.decision_origin, android.net.Uri.parse(address).host.orEmpty()),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            HairlineDivider()
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = dismiss, shape = SettingsTokens.ControlShape,
                    modifier = Modifier.defaultMinSize(minHeight = SettingsTokens.MinActionHeight)) {
                    Text(tr(R.string.docklet_cancel))
                }
                SettingsButton(SettingsAction.Primary, enabled = valid, modifier = Modifier.weight(1f),
                    onClick = {
                        DockletHaptics.confirm(view)
                        install(address)
                    }) {
                    Text(tr(R.string.decision_start))
                }
            }
        }
    }
}

private enum class DownloadSource { Official, Mirror, Custom }
