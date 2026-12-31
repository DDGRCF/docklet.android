package dev.ddgrcf.docklet.ui.runtime

import dev.ddgrcf.docklet.ui.DockletHaptics
import dev.ddgrcf.docklet.ui.HairlineDivider
import dev.ddgrcf.docklet.ui.RefreshIcon
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.groups.CompactionSummary
import dev.ddgrcf.docklet.proto.v1.SessionCompaction
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import dev.ddgrcf.docklet.vm.ContextUsageUi
import dev.ddgrcf.docklet.vm.QuotaInfoUi
import dev.ddgrcf.docklet.vm.QuotaWindowUi
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

internal fun formatCompactTokens(tokens: Long): String = when {
    tokens >= 1_000_000L -> {
        val v = tokens / 1_000_000.0
        String.format(Locale.US, "%.1fM", v).replace(".0M", "M")
    }
    tokens >= 1_000L -> {
        val v = tokens / 1_000.0
        String.format(Locale.US, "%.1fk", v).replace(".0k", "k")
    }
    else -> tokens.toString()
}

internal fun formatQuotaResetTime(
    resetsAtUnixSec: Long,
    now: Instant = Instant.now(),
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    if (resetsAtUnixSec !in 1..253402300799L) return ""
    if (resetsAtUnixSec <= now.epochSecond) return tr(R.string.docklet_waiting_to_refresh)
    val reset = Instant.ofEpochSecond(resetsAtUnixSec).atZone(zone)
    val today = now.atZone(zone).toLocalDate()
    val date = when (reset.toLocalDate()) {
        today -> tr(R.string.docklet_today)
        today.plusDays(1) -> tr(R.string.docklet_tomorrow)
        else -> reset.format(DateTimeFormatter.ofPattern("MM-dd"))
    }
    return tr(R.string.docklet_resets, date, reset.format(DateTimeFormatter.ofPattern("HH:mm")))
}

@Composable
internal fun usageSeverityColor(percent: Int): Color {
    return when {
        percent >= 85 -> MaterialTheme.colorScheme.error
        percent >= 60 -> DockletThemeExtras.colors.warning
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    }
}

@Composable
internal fun SessionUsageSection(
    usage: ContextUsageUi?,
    quota: QuotaInfoUi?,
    isRunning: Boolean,
    isCompacting: Boolean = false,
    refreshingUsage: Boolean = false,
    onCompactContext: (() -> Unit)?,
    onRefreshUsage: (() -> Unit)?,
    compaction: SessionCompaction? = null,
) {
    val extras = DockletThemeExtras.colors
    val view = LocalView.current
    var showTokenDetails by rememberSaveable { mutableStateOf(false) }
    val activeQuota = quota?.takeIf { it.hasDetails }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, extras.hairline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("session_usage_section"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (usage != null) {
                val pct = usage.percent
                val accent = if (pct in 0..100) usageSeverityColor(pct) else MaterialTheme.colorScheme.primary
                val usedLabel = if (usage.usedTokens == 0L && pct < 0) "—" else formatCompactTokens(usage.usedTokens)
                val summaryText = buildString {
                    append(usedLabel)
                    if (usage.maxTokens > 0L) {
                        append(" / ")
                        append(formatCompactTokens(usage.maxTokens))
                    }
                    if (pct in 0..100) {
                        append(" ($pct%)")
                    }
                }
                val hasBreakdown = usage.inputTokens > 0L || usage.outputTokens > 0L ||
                    usage.cacheReadTokens > 0L || usage.hasCost

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = hasBreakdown) {
                                DockletHaptics.tick(view)
                                showTokenDetails = !showTokenDetails
                            }
                            .padding(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = tr(R.string.docklet_context),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (hasBreakdown) {
                                    Icon(
                                        imageVector = if (showTokenDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = if (showTokenDetails) tr(R.string.docklet_collapse_details_2) else tr(R.string.docklet_expand_details_2),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            Text(
                                text = summaryText,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = if (pct >= 60) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (pct in 0..100) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction = (pct / 100f).coerceIn(0f, 1f))
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(accent),
                                )
                            }
                        }
                    }

                    val inlineRefresh = onRefreshUsage?.takeIf { activeQuota == null }
                    if (inlineRefresh != null || onCompactContext != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (inlineRefresh != null) {
                                SettingsRefreshButton(
                                    refreshing = refreshingUsage,
                                    onClick = inlineRefresh,
                                )
                            }
                            if (onCompactContext != null) {
                                SettingsTactileIconButton(
                                    onClick = onCompactContext,
                                    enabled = !isRunning && !isCompacting,
                                    urgent = pct >= 85 && !isCompacting,
                                    dimWhenDisabled = true,
                                    contentDescription = when {
                                        isCompacting -> tr(R.string.docklet_compacting_context)
                                        isRunning -> tr(R.string.docklet_cannot_compact_while_running)
                                        else -> tr(R.string.docklet_compact_context)
                                    },
                                    modifier = Modifier.testTag("settings_compact_button"),
                                ) { contentColor ->
                                    if (isCompacting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 1.8.dp,
                                            color = contentColor,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Compress,
                                            contentDescription = null,
                                            tint = contentColor,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (showTokenDetails && hasBreakdown) {
                    val parts = buildList {
                        if (usage.inputTokens > 0L) add(tr(R.string.docklet_input, formatCompactTokens(usage.inputTokens)))
                        if (usage.cacheReadTokens > 0L) add(tr(R.string.docklet_cache, formatCompactTokens(usage.cacheReadTokens)))
                        if (usage.outputTokens > 0L) add(tr(R.string.docklet_output, formatCompactTokens(usage.outputTokens)))
                        if (usage.hasCost) add(String.format(Locale.US, tr(R.string.docklet_cost_3f), usage.costUsd))
                    }
                    if (parts.isNotEmpty()) {
                        Text(
                            text = parts.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (compaction != null) {
                Column {
                    Text(tr(R.string.docklet_compact_window), style = MaterialTheme.typography.labelMedium)
                    ProvideTextStyle(MaterialTheme.typography.bodySmall) { CompactionSummary(compaction) }
                }
            }

            if (usage != null && activeQuota != null) {
                HairlineDivider()
            }

            if (activeQuota != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (activeQuota.windows.isEmpty() && activeQuota.plan.isNotBlank()) tr(R.string.docklet_subscription_plan) else tr(R.string.docklet_remaining_quota),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (activeQuota.plan.isNotBlank()) {
                                Spacer(Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                                ) {
                                    Text(
                                        text = activeQuota.planLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                    )
                                }
                            }
                            if (activeQuota.summary.isNotBlank()) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = activeQuota.summary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (onRefreshUsage != null) {
                            SettingsRefreshButton(
                                refreshing = refreshingUsage,
                                onClick = onRefreshUsage,
                            )
                        }
                    }

                    QuotaWindowRows(activeQuota.windows)
                }
            }
        }
    }
}

@Composable
private fun SettingsTactileIconButton(
    onClick: () -> Unit,
    enabled: Boolean,
    contentDescription: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    urgent: Boolean = false,
    dimWhenDisabled: Boolean = true,
    content: @Composable (contentColor: Color) -> Unit,
) {
    val extras = DockletThemeExtras.colors
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var hapticFiredOnPress by remember { mutableStateOf(false) }

    LaunchedEffect(pressed, enabled) {
        if (pressed && enabled) {
            DockletHaptics.click(view)
            hapticFiredOnPress = true
        }
    }

    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.88f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "settings_chip_scale",
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            urgent && pressed && enabled -> MaterialTheme.colorScheme.errorContainer
            urgent -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
            (pressed && enabled) || highlighted -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = tween(durationMillis = 90),
        label = "settings_chip_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            urgent -> MaterialTheme.colorScheme.onErrorContainer
            (pressed && enabled) || highlighted -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(durationMillis = 90),
        label = "settings_chip_fg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            urgent && pressed && enabled -> MaterialTheme.colorScheme.error
            (pressed && enabled) || highlighted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            else -> extras.hairline
        },
        animationSpec = tween(durationMillis = 90),
        label = "settings_chip_border",
    )
    val shape = RoundedCornerShape(10.dp)

    Box(
        modifier = modifier
            .size(34.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .then(if (!enabled && dimWhenDisabled) Modifier.alpha(0.42f) else Modifier)
            .clip(shape)
            .background(containerColor, shape)
            .border(
                width = if ((pressed && enabled) || highlighted) 1.dp else 0.5.dp,
                color = borderColor,
                shape = shape,
            )
            .semantics { this.contentDescription = contentDescription }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                enabled = enabled,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = {
                    if (!hapticFiredOnPress && enabled) {
                        DockletHaptics.click(view)
                    }
                    hapticFiredOnPress = false
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        content(contentColor)
    }
}

@Composable
private fun SettingsRefreshButton(
    refreshing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsTactileIconButton(
        onClick = onClick,
        enabled = !refreshing,
        highlighted = refreshing,
        dimWhenDisabled = false,
        contentDescription = if (refreshing) tr(R.string.docklet_refreshing_quota_and_usage) else tr(R.string.docklet_refresh_quota_and_usage),
        modifier = modifier.testTag("settings_refresh_usage_button"),
    ) { contentColor ->
        RefreshIcon(refreshing, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun QuotaWindowRows(windows: List<QuotaWindowUi>) {
    // Agy changes group order with the active model. Keep the rows still and
    // compute text from each snapshot directly, never from the previous row.
    val ordered = remember(windows) {
        windows.sortedBy {
            when {
                it.label.startsWith("Gemini ") -> 0
                it.label.startsWith("Claude/GPT ") -> 1
                else -> 2
            }
        }
    }
    val now by androidx.compose.runtime.produceState(Instant.now(), ordered) {
        while (true) {
            val instant = Instant.now()
            value = instant
            val next = ordered.map { it.resetsAtUnixSec }
                .filter { it > instant.epochSecond && it <= 253402300799L }.minOrNull() ?: break
            delay(((next - instant.epochSecond) * 1000L - instant.nano / 1_000_000L).coerceIn(1L, 60_000L))
        }
    }
    ordered.forEach { window ->
        QuotaWindowRow(window, formatQuotaResetTime(window.resetsAtUnixSec, now))
    }
}

@Composable
private fun QuotaWindowRow(window: QuotaWindowUi, resetText: String) {
    val accent = usageSeverityColor(window.usedPercent)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                modifier = Modifier.weight(1f).padding(end = 6.dp),
                text = buildString {
                    append(window.label.ifBlank { tr(R.string.docklet_window) })
                    append(tr(R.string.docklet_remaining))
                    append(window.remainingPercent)
                    append("%")
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                ),
                color = if (window.usedPercent >= 60) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (resetText.isNotBlank()) {
                Text(
                    text = resetText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction = (window.usedPercent / 100f).coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent),
            )
        }
    }
}
