package dev.ddgrcf.sidekick.ui

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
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
                    Text(tr(R.string.decision_name), style = MaterialTheme.typography.titleMedium)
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
                        SettingsButton(SettingsAction.Primary, onClick = { DecisionTransfer.start(manager) },
                            modifier = Modifier.fillMaxWidth()) {
                            Text(if (state.partial > 0) tr(R.string.decision_resume, state.partial / 1_000_000)
                                else tr(R.string.decision_download))
                        }
                        SettingsButton(SettingsAction.Secondary, onClick = {
                            try {
                                picker.launch(arrayOf("*/*"))
                            } catch (_: ActivityNotFoundException) {
                                Toast.makeText(context, tr(R.string.decision_no_picker), Toast.LENGTH_LONG).show()
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text(tr(R.string.decision_import)) }
                    } else if (state.installed) {
                        Text(tr(when {
                            state.failed -> R.string.decision_failed
                            state.busy -> R.string.decision_running
                            state.loaded -> R.string.decision_loaded
                            else -> R.string.decision_ready
                        }))
                        state.elapsedMs?.let { Text(tr(R.string.decision_elapsed, it)) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SettingsButton(SettingsAction.Primary, onClick = model::benchmark, enabled = !state.busy) {
                                Text(tr(R.string.decision_test))
                            }
                            if (state.loaded) SettingsButton(SettingsAction.Secondary, onClick = model::unload) {
                                Text(tr(R.string.decision_unload))
                            }
                        }
                    }
                    if (!transferring && state.hasFiles) {
                        SettingsButton(SettingsAction.Destructive, onClick = { deleting = true }) {
                            Text(tr(R.string.decision_delete))
                        }
                    }
                }
            }
        }
    }
}
