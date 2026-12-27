package dev.ddgrcf.sidekick.ui

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.decision.*
import dev.ddgrcf.sidekick.i18n.tr

@Composable
internal fun decisionSummary(): String {
    val state by DecisionModel.get(LocalContext.current).state.collectAsStateWithLifecycle()
    return tr(when {
        state.enabled -> R.string.decision_on
        state.installed -> R.string.decision_off
        else -> R.string.decision_intro
    })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DecisionSettingsPage() {
    val context = LocalContext.current
    val model = DecisionModel.get(context)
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
    if (downloading) DecisionDownloadDialog(
        dismiss = { downloading = false },
        install = { url ->
            downloading = false
            DecisionTransfer.start(manager, url = url)
        },
    )
    if (details) ModalBottomSheet(onDismissRequest = { details = false }) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr(R.string.decision_name), style = MaterialTheme.typography.titleMedium)
            Text(tr(R.string.decision_details))
            Text("SHA-256\n${release.sha256}", style = MaterialTheme.typography.bodySmall)
            if (state.loaded) SettingsButton(SettingsAction.Secondary, onClick = model::unload,
                modifier = Modifier.fillMaxWidth()) { Text(tr(R.string.decision_unload)) }
            SettingsButton(SettingsAction.Destructive, onClick = { details = false; deleting = true },
                modifier = Modifier.fillMaxWidth()) { Text(tr(R.string.decision_delete)) }
        }
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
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

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp)) {
        item {
            SettingsSectionTitle(tr(R.string.decision_title), isFirst = true)
            SettingsGroupCard {
                SettingsSwitchRow(
                    title = tr(R.string.decision_switch),
                    subtitle = tr(R.string.decision_privacy),
                    checked = state.enabled,
                    enabled = state.installed,
                    onCheckedChange = model::enable,
                )
            }
        }
        item {
            SettingsSectionTitle(tr(R.string.decision_model))
            SettingsGroupCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr(R.string.decision_name), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        if (state.installed) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                    }
                    Text(tr(R.string.decision_details), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (transferring) {
                        val bytes = work.progress.getLong("bytes", state.partial)
                        LinearProgressIndicator(progress = { bytes.toFloat() / release.bytes }, modifier = Modifier.fillMaxWidth())
                        Text(when {
                            work.progress.getBoolean("verify", false) -> tr(R.string.decision_verifying)
                            work.state == WorkInfo.State.ENQUEUED -> tr(R.string.decision_waiting)
                            else -> tr(R.string.decision_progress, bytes / 1_000_000, release.bytes / 1_000_000)
                        })
                        SettingsButton(SettingsAction.Secondary, onClick = {
                            manager.cancelUniqueWork(DecisionTransfer.NAME)
                        }) { Text(tr(R.string.docklet_cancel)) }
                    } else if (state.ready && !state.installed) {
                        Text(tr(R.string.decision_source, release.bytes / 1_000_000),
                            style = MaterialTheme.typography.bodyMedium)
                        if (work?.state == WorkInfo.State.FAILED) {
                            Text(tr(if (work.outputData.getBoolean("invalid", false)) R.string.decision_invalid
                                else R.string.decision_transfer_failed), color = MaterialTheme.colorScheme.error)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SettingsButton(SettingsAction.Primary, onClick = { downloading = true },
                                modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.CloudDownload, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(tr(R.string.decision_download))
                            }
                            SettingsButton(SettingsAction.Secondary, onClick = {
                                try {
                                    picker.launch(arrayOf("*/*"))
                                } catch (_: ActivityNotFoundException) {
                                    Toast.makeText(context, tr(R.string.decision_no_picker), Toast.LENGTH_LONG).show()
                                }
                            }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.FileOpen, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(tr(R.string.decision_import))
                            }
                        }
                        if (state.partial > 0) Text(tr(R.string.decision_resume, state.partial / 1_000_000))
                    } else if (state.installed) {
                        Text(tr(when {
                            state.failed -> R.string.decision_failed
                            state.busy -> R.string.decision_running
                            state.loaded -> R.string.decision_loaded
                            else -> R.string.decision_ready
                        }))
                        state.elapsedMs?.let { Text(tr(R.string.decision_elapsed, it)) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SettingsButton(SettingsAction.Secondary, onClick = model::benchmark,
                                enabled = !state.busy, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Speed, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(tr(R.string.decision_test))
                            }
                            SettingsButton(SettingsAction.Secondary, onClick = { details = true },
                                modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Info, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(tr(R.string.decision_manage))
                            }
                        }
                    }
                    if (!transferring && !state.installed && state.hasFiles) {
                        SettingsButton(SettingsAction.Destructive, onClick = { deleting = true }) {
                            Text(tr(R.string.decision_delete))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DecisionDownloadDialog(dismiss: () -> Unit, install: (String) -> Unit) {
    var address by rememberSaveable { mutableStateOf(decisionRelease.url) }
    val mirror = address.startsWith("https://hf-mirror.com/")
    val valid = DecisionTransfer.validUrl(address.trim())
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(tr(R.string.decision_install)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(selected = !mirror, onClick = { address = decisionRelease.url },
                        shape = SegmentedButtonDefaults.itemShape(0, 2), icon = {}) {
                        Text(tr(R.string.decision_official))
                    }
                    SegmentedButton(selected = mirror, onClick = { address = decisionRelease.mirror },
                        shape = SegmentedButtonDefaults.itemShape(1, 2), icon = {}) {
                        Text("HF-Mirror")
                    }
                }
                OutlinedTextField(
                    value = address, onValueChange = { address = it },
                    label = { Text(tr(R.string.decision_address)) },
                    maxLines = 3, shape = SettingsTokens.ControlShape,
                    isError = address.isNotBlank() && !valid,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(tr(R.string.decision_url_note),
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            SettingsButton(SettingsAction.Primary, enabled = valid,
                onClick = { install(address.trim()) }) {
                Text(tr(R.string.decision_start))
            }
        },
        dismissButton = {
            SettingsButton(SettingsAction.Quiet, onClick = dismiss) { Text(tr(R.string.docklet_cancel)) }
        },
    )
}
