package dev.ddgrcf.docklet.ui

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.proto.v1.ResourceGroup
import dev.ddgrcf.docklet.proto.v1.WorkstationStatsResponse
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.flow

internal typealias StatsRequest = suspend (String) -> WorkstationStatsResponse

internal data class StationSample(val snapshot: WorkstationStatsResponse? = null, val failed: Boolean = false)

// 资源面板与投屏浮条只在可见时订阅。串行请求避免弱网积压，不将上次连接的读数作为实时数据。
internal fun stationSamples(request: suspend () -> WorkstationStatsResponse) = flow {
    emit(StationSample())
    while (true) {
        val next = try {
            StationSample(request())
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            StationSample(failed = true)
        }
        emit(next)
        delay(2_000)
    }
}

@Composable
internal fun rememberStationSample(id: String, request: StatsRequest): StationSample = key(id) {
    val fetch by rememberUpdatedState(request)
    val samples = remember { stationSamples { fetch(id) } }
    val sample by samples.collectAsStateWithLifecycle(
        initialValue = StationSample(), minActiveState = Lifecycle.State.RESUMED,
    )
    sample
}

@Composable
internal fun WorkstationTitle(id: String, name: String, online: Boolean, request: StatsRequest) {
    var open by rememberSaveable(id) { mutableStateOf(false) }
    val view = LocalView.current
    val title = tr(R.string.station_resources)
    Row(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClickLabel = title) {
                DockletHaptics.tick(view)
                open = true
            }
            .heightIn(min = 48.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Text(name, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(
            ActionIcons.Gauge,
            title,
            Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
        )
    }
    if (!open) return
    val sample = if (online) rememberStationSample(id, request) else null
    DockletSheet(onDismissRequest = { open = false }) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.82f).navigationBarsPadding().padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Text(name, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton({ open = false }) { Icon(Icons.Rounded.Close, tr(R.string.docklet_close)) }
            }
            val snapshot = sample?.snapshot
            if (snapshot != null) {
                ResourceDetails(snapshot)
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    when {
                        sample == null -> Text(tr(R.string.docklet_offline))
                        sample.failed -> Text(tr(R.string.station_retrying))
                        else -> CircularProgressIndicator()
                    }
                }
            }
        }
    }
}

internal fun cpuLabel(permille: Long) =
    if (permille in 0L..1000L) "${permille / 10}.${permille % 10}%" else "—"

private const val GiB = 1_073_741_824L

private fun memory(bytes: Long) = when {
    bytes < 0L -> "—"
    bytes >= GiB -> tr(R.string.station_gib, bytes / GiB.toDouble())
    else -> formatByteSize(bytes)
}

private fun WorkstationStatsResponse.liveEncoder(): String {
    if (!streaming) return tr(R.string.station_inactive)
    val implementation = listOf(codec, encoder).filter(String::isNotBlank).joinToString(" · ")
    return implementation.ifBlank { tr(R.string.docklet_unknown) }
}

// 性能计数器预热时仍可能收到独立的编码数据。真正的运行时长为零或仅 CPU 未完成采样时照常显示。
private val WorkstationStatsResponse.warmingUp: Boolean
    get() = cpu_permille < 0 && total_bytes == 0L && uptime_seconds == 0L && groups.isEmpty()

internal fun WorkstationStatsResponse.previewLabel(): String = buildList {
    add(if (warmingUp) tr(R.string.station_sampling) else "CPU ${cpuLabel(cpu_permille)}")
    if (total_bytes > 0 && used_bytes >= 0) add(memory(used_bytes))
    if (streaming) {
        add(liveEncoder())
        if (encode_us > 0) add(tr(R.string.station_encode_time, encode_us / 1000.0))
    }
}.joinToString(" · ")

@Composable
private fun ResourceDetails(stats: WorkstationStatsResponse) {
    val colors = MaterialTheme.colorScheme
    val styles = MaterialTheme.typography
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Detail("CPU", cpuLabel(stats.cpu_permille))
                if (stats.cpu_permille in 0L..1000L) LinearProgressIndicator(
                    progress = { stats.cpu_permille / 1000f }, modifier = Modifier.fillMaxWidth(),
                )
                val available = stats.total_bytes > 0 && stats.used_bytes in 0L..stats.total_bytes
                Detail(tr(R.string.station_memory), if (available)
                    "${memory(stats.used_bytes)} / ${memory(stats.total_bytes)}" else "—")
                if (available) LinearProgressIndicator(
                    progress = { stats.used_bytes.toFloat() / stats.total_bytes }, modifier = Modifier.fillMaxWidth(),
                    color = colors.tertiary,
                )
                val uptime = if (stats.warmingUp) tr(R.string.station_sampling)
                    else tr(R.string.station_uptime, DateUtils.formatElapsedTime(stats.uptime_seconds.coerceAtLeast(0)))
                Text(uptime, style = styles.bodySmall, color = colors.onSurfaceVariant)
            }
        }
        if (stats.groups.isNotEmpty()) {
            Processes(stats.groups)
            Text(tr(R.string.station_process_hint), style = styles.bodySmall, color = colors.onSurfaceVariant)
        }
        HorizontalDivider()
        Text(tr(R.string.station_graphics), style = styles.titleMedium)
        val unknown = tr(if (stats.probing) R.string.station_probing else R.string.docklet_unknown)
        Detail(tr(R.string.station_devices), stats.devices.joinToString("\n").ifBlank { unknown })
        Detail(tr(R.string.station_candidates), stats.encoders.joinToString("\n").ifBlank { unknown })
        Detail(tr(R.string.station_preferred), stats.preferred.ifBlank { unknown })
        Detail(tr(R.string.station_actual), stats.liveEncoder())
        if (stats.streaming) {
            if (stats.encode_us > 0) Detail(tr(R.string.station_cost), tr(R.string.station_encode_time, stats.encode_us / 1000.0))
            if (stats.efficient == "yes" || stats.efficient == "no") {
                Detail(tr(R.string.station_efficient), tr(if (stats.efficient == "yes") R.string.station_yes else R.string.station_no))
            }
        }
        Text(tr(R.string.station_hardware_hint), style = styles.bodySmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1.7f), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.End)
    }
}

@Composable
private fun Processes(groups: List<ResourceGroup>) {
    @Composable fun line(label: String, cpu: String, rss: String) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, Modifier.weight(1.5f))
            Text(cpu, Modifier.weight(.8f), textAlign = TextAlign.End)
            Text(rss, Modifier.weight(1f), textAlign = TextAlign.End)
        }
    }
    ProvideTextStyle(MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)) {
        line(tr(R.string.station_processes), "CPU", "RSS")
    }
    ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
        for (group in groups) {
            val name = if (group.name == "Other") tr(R.string.station_other) else group.name
            line("$name × ${group.processes}", cpuLabel(group.cpu_permille), memory(group.rss_bytes))
        }
    }
}
