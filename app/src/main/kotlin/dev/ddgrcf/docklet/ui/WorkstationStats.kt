package dev.ddgrcf.docklet.ui

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.proto.v1.ResourceGroup
import dev.ddgrcf.docklet.proto.v1.WorkstationStatsResponse
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.flow
import kotlin.math.roundToInt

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
        val snapshot = sample?.snapshot
        val extras = DockletThemeExtras.colors
        val colors = MaterialTheme.colorScheme
        Column(Modifier.fillMaxWidth().fillMaxHeight(.82f).navigationBarsPadding().padding(horizontal = 20.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .background(
                                    when {
                                        snapshot != null -> extras.runningDot
                                        sample == null -> colors.onSurfaceVariant.copy(alpha = 0.45f)
                                        sample.failed -> extras.warning
                                        else -> colors.primary
                                    },
                                    CircleShape,
                                ),
                        )
                        val subtitle = when {
                            snapshot != null && !snapshot.warmingUp ->
                                "$name · ${tr(R.string.station_uptime, DateUtils.formatElapsedTime(snapshot.uptime_seconds.coerceAtLeast(0)))}"
                            else -> name
                        }
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                IconButton({ open = false }) { Icon(Icons.Rounded.Close, tr(R.string.docklet_close)) }
            }
            if (snapshot != null) {
                ResourceDetails(snapshot)
            } else {
                StationEmptyState(sample = sample)
            }
        }
    }
}

@Composable
private fun StationEmptyState(sample: StationSample?) {
    val colors = MaterialTheme.colorScheme
    val extras = DockletThemeExtras.colors
    val offline = sample == null
    val failed = sample?.failed == true
    Box(Modifier.fillMaxSize().padding(bottom = 32.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                modifier = Modifier.size(52.dp),
                shape = RoundedCornerShape(14.dp),
                color = colors.surfaceContainerLow,
                border = BorderStroke(0.5.dp, extras.hairline),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    when {
                        offline -> Icon(
                            Icons.Rounded.CloudOff,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                            tint = colors.onSurfaceVariant,
                        )
                        failed -> Icon(
                            ActionIcons.Gauge,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                            tint = extras.warning,
                        )
                        else -> CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.2.dp,
                            color = colors.primary,
                        )
                    }
                }
            }
            Text(
                text = when {
                    offline -> tr(R.string.docklet_offline)
                    failed -> tr(R.string.station_retrying)
                    else -> tr(R.string.station_sampling)
                },
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
            )
            if (offline || failed) {
                Text(
                    text = tr(if (offline) R.string.station_offline_hint else R.string.station_retrying_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            if (failed) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .width(96.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = extras.warning,
                    trackColor = colors.surfaceContainerHighest,
                )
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
private fun metricSeverityColor(percent: Float): Color = when {
    percent >= 85f -> MaterialTheme.colorScheme.error
    percent >= 60f -> DockletThemeExtras.colors.warning
    else -> MaterialTheme.colorScheme.primary
}

@Composable
private fun ResourceDetails(stats: WorkstationStatsResponse) {
    val colors = MaterialTheme.colorScheme
    val extras = DockletThemeExtras.colors
    val styles = MaterialTheme.typography
    val cardShape = RoundedCornerShape(12.dp)
    val cardBorder = BorderStroke(0.5.dp, extras.hairline)

    val cpuValid = stats.cpu_permille in 0L..1000L
    val cpuPercent = if (cpuValid) stats.cpu_permille / 10f else 0f
    val cpuAccent = if (cpuValid) metricSeverityColor(cpuPercent) else colors.onSurfaceVariant
    val cpuStatus = when {
        !cpuValid -> "—"
        cpuPercent >= 85f -> tr(R.string.station_load_high)
        cpuPercent >= 60f -> tr(R.string.station_load_elevated)
        else -> tr(R.string.station_load_normal)
    }

    val memAvailable = stats.total_bytes > 0 && stats.used_bytes in 0L..stats.total_bytes
    val memFraction = if (memAvailable) (stats.used_bytes.toFloat() / stats.total_bytes).coerceIn(0f, 1f) else 0f
    val memPercent = (memFraction * 100f).roundToInt()
    val memAccent = if (memAvailable) metricSeverityColor(memFraction * 100f) else colors.onSurfaceVariant

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 双列 Bento 核心指标卡（CPU + 内存）
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MetricBentoCard(
                label = "CPU",
                trailing = cpuStatus,
                trailingColor = cpuAccent,
                value = cpuLabel(stats.cpu_permille),
                valueColor = if (cpuValid && cpuPercent >= 60f) cpuAccent else colors.onSurface,
                subtitle = if (stats.warmingUp) tr(R.string.station_sampling) else tr(R.string.station_cpu_subtitle),
                progress = if (cpuValid) (stats.cpu_permille / 1000f).coerceIn(0f, 1f) else null,
                barColor = cpuAccent,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            MetricBentoCard(
                label = tr(R.string.station_memory),
                trailing = if (memAvailable) "$memPercent%" else "—",
                trailingColor = memAccent,
                value = if (memAvailable) memory(stats.used_bytes) else "—",
                valueColor = if (memAvailable && memPercent >= 60) memAccent else colors.onSurface,
                subtitle = if (memAvailable) tr(R.string.station_memory_total, memory(stats.total_bytes)) else "—",
                progress = if (memAvailable) memFraction else null,
                barColor = memAccent,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }

        if (stats.groups.isNotEmpty()) {
            Text(
                tr(R.string.station_processes),
                style = styles.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp, top = 2.dp),
            )
            Surface(shape = cardShape, color = colors.surface, border = cardBorder) {
                Processes(stats.groups)
            }
            Text(
                tr(R.string.station_process_hint),
                style = styles.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }

        Text(
            tr(R.string.station_graphics),
            style = styles.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(start = 2.dp, top = 2.dp),
        )
        Surface(shape = cardShape, color = colors.surface, border = cardBorder) {
            Column(Modifier.fillMaxWidth()) {
                val liveBg = if (stats.streaming) extras.runningDot.copy(alpha = 0.12f) else colors.surfaceContainerLow
                Row(
                    Modifier.fillMaxWidth().background(liveBg).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .background(
                                if (stats.streaming) extras.runningDot else colors.onSurfaceVariant.copy(alpha = 0.4f),
                                CircleShape,
                            ),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            stats.liveEncoder(),
                            style = styles.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val streamMeta = if (stats.streaming) {
                            buildList {
                                if (stats.encode_us > 0) {
                                    add("${tr(R.string.station_cost)} ${tr(R.string.station_encode_time, stats.encode_us / 1000.0)}")
                                }
                                if (stats.efficient == "yes" || stats.efficient == "no") {
                                    val yn = tr(if (stats.efficient == "yes") R.string.station_yes else R.string.station_no)
                                    add("${tr(R.string.station_efficient)}：$yn")
                                }
                            }.joinToString(" · ")
                        } else {
                            tr(R.string.station_streaming_idle_hint)
                        }
                        if (streamMeta.isNotBlank()) {
                            Text(
                                streamMeta,
                                style = styles.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = colors.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = colors.surface,
                        border = BorderStroke(0.5.dp, extras.hairline),
                    ) {
                        Text(
                            tr(if (stats.streaming) R.string.station_streaming_active else R.string.station_streaming_idle),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            style = styles.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (stats.streaming) extras.runningDot else colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                HairlineDivider()
                val unknown = tr(if (stats.probing) R.string.station_probing else R.string.docklet_unknown)
                DetailRow(tr(R.string.station_devices), stats.devices.joinToString("\n").ifBlank { unknown })
                HairlineDivider()
                DetailRow(tr(R.string.station_candidates), stats.encoders.joinToString("\n").ifBlank { unknown }, mono = true)
                HairlineDivider()
                DetailRow(tr(R.string.station_preferred), stats.preferred.ifBlank { unknown }, mono = true)
            }
        }
        Text(
            tr(R.string.station_hardware_hint),
            style = styles.bodySmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

@Composable
private fun MetricBentoCard(
    label: String,
    trailing: String,
    trailingColor: Color,
    value: String,
    valueColor: Color,
    subtitle: String,
    progress: Float?,
    barColor: Color,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val extras = DockletThemeExtras.colors
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
        border = BorderStroke(0.5.dp, extras.hairline),
    ) {
        Column(
            Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.onSurfaceVariant)
                Text(
                    trailing,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                    color = trailingColor,
                    maxLines = 1,
                )
            }
            Text(
                value,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f, fill = false))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(colors.surfaceContainerHighest),
            ) {
                if (progress != null) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress)
                            .clip(RoundedCornerShape(3.dp))
                            .background(barColor),
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, mono: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            label,
            Modifier.weight(0.95f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            Modifier.weight(1.55f),
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = FontWeight.Medium,
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun Processes(groups: List<ResourceGroup>) {
    val colors = MaterialTheme.colorScheme
    @Composable fun row(label: String, cpu: String, rss: String, header: Boolean = false) {
        val style = if (header) {
            MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
        } else {
            MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
        }
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (header) Modifier.background(colors.surfaceContainerLow) else Modifier)
                .padding(horizontal = 12.dp, vertical = if (header) 8.dp else 9.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                Modifier.weight(1.5f),
                style = if (header) style else style.copy(fontWeight = FontWeight.Medium),
                color = if (header) colors.onSurfaceVariant else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                cpu,
                Modifier.weight(.75f),
                style = style,
                color = if (header) colors.onSurfaceVariant else colors.onSurface,
                textAlign = TextAlign.End,
                maxLines = 1,
            )
            Text(
                rss,
                Modifier.weight(1f),
                style = style,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.End,
                maxLines = 1,
            )
        }
    }
    Column(Modifier.fillMaxWidth()) {
        row(tr(R.string.station_processes), "CPU", "RSS", header = true)
        HairlineDivider()
        groups.forEachIndexed { index, group ->
            if (index > 0) HairlineDivider()
            val name = if (group.name == "Other") tr(R.string.station_other) else group.name
            row("$name × ${group.processes}", cpuLabel(group.cpu_permille), memory(group.rss_bytes))
        }
    }
}
