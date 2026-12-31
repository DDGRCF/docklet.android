package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.quantity
import dev.ddgrcf.docklet.i18n.tr
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.core.relay.ConnectionState
import dev.ddgrcf.docklet.data.RestoreStatus
import dev.ddgrcf.docklet.data.SessionActivityState
import dev.ddgrcf.docklet.data.SessionLiveActivity
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun HairlineDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 0.5.dp,
        color = DockletThemeExtras.colors.hairline,
    )
}

@Composable
fun ConnectionStatusPill(
    state: ConnectionState,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val extras = DockletThemeExtras.colors
    val icon: ImageVector?
    val tint: Color
    val label: String
    when (state) {
        ConnectionState.CONNECTED -> {
            icon = null
            tint = extras.runningDot
            label = tr(R.string.docklet_connected)
        }
        ConnectionState.CONNECTING -> {
            icon = Icons.Rounded.Sync
            tint = extras.warning
            label = tr(R.string.docklet_connecting)
        }
        ConnectionState.OFFLINE -> {
            icon = Icons.Rounded.CloudOff
            tint = MaterialTheme.colorScheme.error
            label = tr(R.string.docklet_offline)
        }
    }

    Row(
        modifier = modifier
            .then(
                if (compact) Modifier.semantics(mergeDescendants = true) { contentDescription = label }
                else Modifier,
            )
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(15.dp),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(tint, CircleShape),
            )
        }
        if (!compact) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
            )
        }
    }
}

@Composable
fun ToolIcon(
    tool: String,
    size: Dp = 22.dp,
    contentDescription: String? = tool,
    modifier: Modifier = Modifier,
) {
    val isDark = DockletThemeExtras.colors.isDark
    Icon(
        imageVector = ToolVisuals.icon(tool),
        contentDescription = contentDescription,
        tint = ToolVisuals.iconTint(tool, isDark),
        modifier = modifier.size(size),
    )
}

@Composable
internal fun SessionActivityBadge(
    activity: SessionLiveActivity?,
    restore: RestoreStatus? = null,
    compact: Boolean = false,
    details: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val extras = DockletThemeExtras.colors
    val warning = extras.warning
    val completed = activity?.state == SessionActivityState.IDLE && activity.unseenCompletion
    val (label, icon, tone) = when (activity?.state) {
        SessionActivityState.WORKING -> Triple(tr(R.string.docklet_working_2), null, extras.runningDot)
        SessionActivityState.IDLE -> if (completed) Triple(tr(R.string.docklet_completed), null, colors.primary)
            else Triple(tr(R.string.docklet_idle), null, colors.onSurfaceVariant)
        SessionActivityState.INPUT -> Triple(tr(R.string.docklet_waiting_for_your_answer), Icons.Rounded.HelpOutline, warning)
        SessionActivityState.APPROVAL -> Triple(tr(R.string.docklet_awaiting_approval), Icons.Rounded.GppMaybe, warning)
        SessionActivityState.ERROR -> Triple(tr(R.string.docklet_unexpected_interruptions), Icons.Rounded.ErrorOutline, colors.error)
        null -> when (restore) {
            RestoreStatus.RUNNING -> Triple(tr(R.string.docklet_resuming), Icons.Rounded.Restore, colors.secondary)
            RestoreStatus.RETRYING -> Triple(tr(R.string.docklet_retrying), Icons.Rounded.Sync, warning)
            RestoreStatus.FAILED -> Triple(tr(R.string.docklet_recovery_failed), Icons.Rounded.ErrorOutline, colors.error)
            null -> return
        }
    }
    val size = if (compact) 16.dp else 22.dp
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.size(size).clearAndSetSemantics { if (!details) contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            when {
                icon != null -> Icon(icon, null, Modifier.size(size), tint = tone)
                completed -> Box(Modifier.size(8.dp).background(tone, CircleShape))
                activity?.state == SessionActivityState.IDLE ->
                    Box(Modifier.size(6.dp).background(tone.copy(alpha = .65f), CircleShape))
                else -> BreathingStatusDot(color = tone, size = size, coreSize = if (compact) 6.dp else 8.dp)
            }
        }
        if (details) {
            // 只在长按菜单显示状态文案和耗时，列表不需要为每个工作中的会话启动计时器。
            val elapsed = if (activity?.state == SessionActivityState.WORKING && activity.sinceMs > 0L) {
                var now by remember(activity.sinceMs) { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(activity.sinceMs) {
                    while (true) {
                        delay(1000L)
                        now = System.currentTimeMillis()
                    }
                }
                val seconds = (now - activity.sinceMs).coerceAtLeast(0L) / 1000L
                when {
                    seconds < 60 -> quantity(R.plurals.docklet_seconds, seconds)
                    seconds < 3600 -> quantity(R.plurals.docklet_minutes, seconds / 60)
                    else -> quantity(R.plurals.docklet_hours, seconds / 3600)
                }
            } else ""
            val detail = activity?.statusText.orEmpty().trim().takeUnless { it == label }.orEmpty()
            Text(
                listOf(label, elapsed, detail).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = tone,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    trailing: String? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val extras = DockletThemeExtras.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            modifier = Modifier.size(52.dp),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.75.dp, extras.hairline),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(Modifier.height(18.dp))
            FilledTonalButton(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.defaultMinSize(minHeight = 44.dp),
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun ErrorBanner(
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                TextButton(
                    onClick = onAction,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

/** 柔和呼吸灯圆点：外层扩散光晕 + 内层核心微弱呼吸，纯 GPU 合成零布局重绘。 */
@Composable
internal fun BreathingStatusDot(
    color: Color,
    size: Dp = 20.dp,
    coreSize: Dp = 8.dp,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "breathing_status_dot")
    val ringProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "breathing_ring",
    )
    val coreScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.86f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breathing_core",
    )
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(coreSize)
                .graphicsLayer {
                    val scale = 1f + 1.25f * ringProgress
                    scaleX = scale
                    scaleY = scale
                    alpha = (1f - ringProgress).coerceIn(0f, 1f) * 0.42f
                }
                .background(color, CircleShape),
        )
        Box(
            modifier = Modifier
                .size(coreSize)
                .graphicsLayer {
                    scaleX = coreScale
                    scaleY = coreScale
                }
                .background(color, CircleShape),
        )
    }
}

/**
 * 分离大尺寸无障碍触摸热区与紧贴内容的圆角按压反馈：
 * 外层承接点击与最小热区（无整块矩形波纹），内层仅围绕可见内容绘制紧凑圆角涟漪。
 */
@Composable
internal fun CompactRippleTarget(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    role: Role? = Role.Button,
    onClickLabel: String? = null,
    contentAlignment: Alignment = Alignment.Center,
    rippleShape: Shape = RoundedCornerShape(8.dp),
    ripplePadding: PaddingValues = PaddingValues(horizontal = 7.dp, vertical = 5.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = role,
            onClickLabel = onClickLabel,
            onClick = onClick,
        ),
        contentAlignment = contentAlignment,
    ) {
        Box(
            modifier = Modifier
                .clip(rippleShape)
                .indication(interactionSource, LocalIndication.current)
                .padding(ripplePadding),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}

/** 统一顶栏右侧操作图标按钮：收口光学尺寸、着色与触觉反馈。 */
@Composable
internal fun TopBarActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    iconSize: Dp = DockletIconTokens.TopBarAction,
    strongHaptic: Boolean = false,
) {
    val view = LocalView.current
    IconButton(
        onClick = {
            if (strongHaptic) DockletHaptics.click(view) else DockletHaptics.tick(view)
            onClick()
        },
        enabled = enabled,
        modifier = modifier,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
internal fun RefreshIconButton(
    refreshing: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    iconModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
) {
    val status = if (refreshing) tr(R.string.docklet_refreshing) else null
    IconButton(
        onClick = onClick,
        enabled = enabled && !refreshing,
        modifier = modifier.semantics { if (status != null) stateDescription = status },
    ) {
        RefreshIcon(
            refreshing = refreshing,
            contentDescription = contentDescription,
            modifier = iconModifier,
            tint = when {
                refreshing -> MaterialTheme.colorScheme.primary
                enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
        )
    }
}

@Composable
internal fun RefreshIcon(
    refreshing: Boolean,
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val rotation = if (refreshing) {
        rememberInfiniteTransition(label = "refresh").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(850, easing = LinearEasing)),
            label = "refresh_rotation",
        )
    } else null
    Icon(
        imageVector = ActionIcons.Refresh,
        contentDescription = contentDescription,
        tint = tint,
        modifier = if (rotation == null) modifier else modifier.graphicsLayer { rotationZ = rotation.value },
    )
}

internal fun ColorScheme.sendButtonBackground(enabled: Boolean) =
    if (enabled) primary else primaryContainer

internal fun ColorScheme.sendButtonForeground(enabled: Boolean) =
    if (enabled) onPrimary else onPrimaryContainer.copy(alpha = 0.86f)

internal object SessionStopStyle {
    val icon get() = Icons.Rounded.Stop
    val background: Color @Composable get() = MaterialTheme.colorScheme.errorContainer
    val foreground: Color @Composable get() = MaterialTheme.colorScheme.onErrorContainer
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SwipeRevealActionRow(
    revealed: Boolean,
    actionLabel: String?,
    actionContentDescription: String,
    onRevealChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onAction: () -> Unit,
    clickEnabled: Boolean = true,
    backgroundColor: Color = MaterialTheme.colorScheme.background,
    actionIcon: ImageVector = Icons.Rounded.DeleteOutline,
    actionContainerColor: Color = MaterialTheme.colorScheme.error,
    actionContentColor: Color = MaterialTheme.colorScheme.onError,
    content: @Composable () -> Unit,
) {
    val actionWidthDp = if (actionLabel == null) 64.dp else 84.dp
    val actionWidthPx = with(LocalDensity.current) { actionWidthDp.toPx() }
    val offsetX = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current

    LaunchedEffect(revealed, isDragging, actionWidthPx) {
        if (isDragging) return@LaunchedEffect
        val target = if (revealed) -actionWidthPx else 0f
        if (abs(offsetX.value - target) > 0.5f) {
            offsetX.animateTo(target, tween(180))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clipToBounds(),
    ) {
        val actionVisible = revealed || offsetX.value < 0f
        if (actionVisible) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(actionWidthDp)
                    .fillMaxHeight()
                    .background(actionContainerColor)
                    .clickable(enabled = revealed || offsetX.value <= -actionWidthPx * 0.45f) {
                        DockletHaptics.heavy(view)
                        onAction()
                    }
                    .testTag("swipe_action_$actionContentDescription"),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(
                        imageVector = actionIcon,
                        contentDescription = actionContentDescription,
                        tint = actionContentColor,
                        modifier = Modifier.size(if (actionLabel == null) 22.dp else 20.dp),
                    )
                    if (actionLabel != null) Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = actionContentColor,
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .background(backgroundColor)
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        val next = (offsetX.value + delta).coerceIn(-actionWidthPx, 0f)
                        scope.launch { offsetX.snapTo(next) }
                    },
                    onDragStarted = {
                        isDragging = true
                        if (revealed) {
                            onRevealChange(true)
                        }
                    },
                    onDragStopped = {
                        isDragging = false
                        val open = offsetX.value <= -actionWidthPx * 0.45f
                        onRevealChange(open)
                        scope.launch { offsetX.animateTo(if (open) -actionWidthPx else 0f, tween(180)) }
                    },
                )
                .combinedClickable(
                    onClick = {
                        if (revealed) {
                            onRevealChange(false)
                        } else if (clickEnabled) {
                            onClick()
                        }
                    },
                    onLongClick = {
                        if (revealed) {
                            onRevealChange(false)
                        }
                        DockletHaptics.heavy(view)
                        onLongClick()
                    },
                ),
        ) {
            content()
        }
    }
}

@Composable
internal fun rememberSkeletonPulseAlpha(): Float {
    val transition = rememberInfiniteTransition(label = "skeleton_pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeleton_alpha",
    )
    return alpha
}

@Composable
internal fun ListRowSkeleton(
    count: Int = 3,
    modifier: Modifier = Modifier,
) {
    val alpha = rememberSkeletonPulseAlpha()
    val barColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val subtleColor = MaterialTheme.colorScheme.surfaceContainer
    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(alpha),
    ) {
        repeat(count) { idx ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 68.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .background(barColor, CircleShape),
                )
                Spacer(Modifier.width(14.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (idx % 2 == 0) 0.56f else 0.42f)
                            .height(14.dp)
                            .background(barColor, RoundedCornerShape(6.dp)),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (idx % 2 == 0) 0.78f else 0.64f)
                            .height(11.dp)
                            .background(subtleColor, RoundedCornerShape(6.dp)),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(18.dp)
                        .background(subtleColor, RoundedCornerShape(6.dp)),
                )
            }
            if (idx < count - 1) {
                HairlineDivider(Modifier.padding(start = 52.dp))
            } else {
                HairlineDivider()
            }
        }
    }
}

@Composable
internal fun SheetActionRow(
    icon: ImageVector,
    label: String,
    subtitle: String? = null,
    destructive: Boolean = false,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val view = LocalView.current
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    if (destructive) HairlineDivider(Modifier.padding(vertical = 4.dp))
    Surface(
        onClick = {
            if (destructive) DockletHaptics.heavy(view) else DockletHaptics.tick(view)
            onClick()
        },
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp),
                tint = if (destructive) tint else iconTint)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = label, style = MaterialTheme.typography.bodyLarge, color = tint,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (selected) Icon(Icons.Rounded.Check, tr(R.string.docklet_selected), Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary)
        }
    }
}
