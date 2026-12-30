package dev.ddgrcf.docklet.ui.runtime

import dev.ddgrcf.docklet.ui.DockletHaptics
import dev.ddgrcf.docklet.ui.DockletMotion
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import dev.ddgrcf.docklet.vm.RuntimeModeUi
import dev.ddgrcf.docklet.vm.SessionConfigUi
import kotlin.math.abs
import kotlin.math.roundToInt

fun shortenModelLabel(raw: String): String {
    val t = raw.trim()
    if (t.isEmpty()) return tr(R.string.docklet_default_model)
    return t.substringAfterLast('/').ifBlank { t }
}

private fun isOffThinkingLevel(level: String): Boolean {
    val normalized = level.trim()
    return normalized.isEmpty() ||
        normalized.equals("off", ignoreCase = true) ||
        normalized.equals("none", ignoreCase = true)
}

internal fun thinkingLevelRank(level: String): Int = when (level.trim().lowercase()) {
    "", "off", "none" -> 0
    "minimal" -> 1
    "low" -> 2
    "medium" -> 3
    "high" -> 4
    "xhigh" -> 5
    "max" -> 6
    else -> -1
}

internal fun clampThinkingLevel(current: String, levels: List<String>): String {
    if (levels.isEmpty()) return current
    val trimmed = current.trim()
    levels.firstOrNull { it.equals(trimmed, ignoreCase = true) }?.let { return it }
    val wantRank = thinkingLevelRank(trimmed)
    if (wantRank < 0) return levels.first()
    var upBest: String? = null
    var upRank = Int.MAX_VALUE
    var downBest: String? = null
    var downRank = -1
    for (lvl in levels) {
        val rank = thinkingLevelRank(lvl)
        if (rank < 0) continue
        if (rank >= wantRank && rank < upRank) {
            upBest = lvl
            upRank = rank
        }
        if (rank <= wantRank && rank > downRank) {
            downBest = lvl
            downRank = rank
        }
    }
    return upBest ?: downBest ?: levels.first()
}

internal fun resolveActiveThinkingLevels(config: SessionConfigUi): List<String> {
    val activeModel = config.availableModels.firstOrNull { it.id == config.model }
        ?: config.availableModels.firstOrNull { config.model.isBlank() && it.current }
    return activeModel?.thinkingLevels?.takeIf { it.isNotEmpty() } ?: config.availableThinkingLevels
}

internal fun aiPrismSpectrumColors(isDark: Boolean): List<Color> = if (isDark) {
    listOf(
        Color(0xFF5EEAD4), // Aqua mist
        Color(0xFF38BDF8), // Glacier cyan
        Color(0xFF4F8BFF), // Electric sapphire
        Color(0xFFFDBA74), // Champagne gold
        Color(0xFFFB7185), // Solar rose plasma
    )
} else {
    listOf(
        Color(0xFF0D9488),
        Color(0xFF0284C7),
        Color(0xFF2563EB),
        Color(0xFFEA580C),
        Color(0xFFE11D48),
    )
}

internal fun thinkingEffortFraction(level: String, levels: List<String>): Float {
    val trimmed = level.trim()
    if (isOffThinkingLevel(trimmed)) return 0f
    val active = levels.filterNot { isOffThinkingLevel(it) }
    val activeIdx = active.indexOfFirst { it.equals(trimmed, ignoreCase = true) }
    if (activeIdx >= 0) {
        return if (active.size <= 1) {
            0.5f
        } else {
            (activeIdx.toFloat() / (active.size - 1).toFloat()).coerceIn(0f, 1f)
        }
    }
    return when (trimmed.lowercase()) {
        "minimal" -> 0.1f
        "low" -> 0.25f
        "medium" -> 0.5f
        "high" -> 0.8f
        "xhigh", "max" -> 1f
        else -> 0.5f
    }
}

internal fun sampleAiPrismSpectrum(fraction: Float, isDark: Boolean): Color {
    val stops = aiPrismSpectrumColors(isDark)
    val clamped = fraction.coerceIn(0f, 1f)
    if (clamped <= 0f) return stops.first()
    if (clamped >= 1f) return stops.last()
    val scaled = clamped * (stops.size - 1)
    val index = scaled.toInt().coerceIn(0, stops.size - 2)
    return lerp(stops[index], stops[index + 1], scaled - index)
}

internal fun thinkingEffortAccentColor(
    level: String,
    levels: List<String>,
    isDark: Boolean,
): Color {
    if (isOffThinkingLevel(level)) return Color(0xFF64748B)
    return sampleAiPrismSpectrum(thinkingEffortFraction(level, levels), isDark)
}

@Composable
fun ComposerConfigIcon(
    config: SessionConfigUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val availableThinkingLevels = remember(config.availableThinkingLevels, config.model, config.availableModels) {
        resolveActiveThinkingLevels(config)
    }
    val rawThinking = config.thinkingLevel.trim()
    val thinking = remember(rawThinking, availableThinkingLevels) {
        if (rawThinking.isEmpty()) "" else clampThinkingLevel(rawThinking, availableThinkingLevels)
    }
    val isThinkingActive = !isOffThinkingLevel(thinking) && availableThinkingLevels.isNotEmpty()
    val isDark = DockletThemeExtras.colors.isDark
    val thinkingAccent by animateColorAsState(
        targetValue = thinkingEffortAccentColor(thinking, availableThinkingLevels, isDark),
        label = "composerConfigIconAccent",
    )
    val nonDefaultMode = config.runtimeMode != RuntimeModeUi.APPROVAL_REQUIRED &&
        config.runtimeMode != RuntimeModeUi.UNSPECIFIED
    val ctxPercent = config.contextUsage?.percent ?: -1
    val showRing = ctxPercent in 0..100
    val ringColor = if (showRing) usageSeverityColor(ctxPercent) else Color.Transparent
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var hapticFiredOnPress by remember { mutableStateOf(false) }

    LaunchedEffect(pressed) {
        if (pressed) {
            DockletHaptics.click(view)
            hapticFiredOnPress = true
        }
    }

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = tween(DockletMotion.Press),
        label = "composerConfigIconScale",
    )
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        Box(
            modifier = Modifier
                .testTag("composer_config_pill")
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.foundation.LocalIndication.current,
                    role = androidx.compose.ui.semantics.Role.Button,
                ) {
                    if (!hapticFiredOnPress) DockletHaptics.click(view)
                    hapticFiredOnPress = false
                    onClick()
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (showRing) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokePx = 2.dp.toPx()
                        val inset = strokePx / 2f + 1.dp.toPx()
                        val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                        val topLeft = Offset(inset, inset)
                        drawArc(
                            color = trackColor,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                        val sweep = (ctxPercent.coerceIn(0, 100) / 100f) * 360f
                        if (sweep > 0f) {
                            drawArc(
                                color = ringColor,
                                startAngle = -90f,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round),
                            )
                        }
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.Psychology,
                    contentDescription = if (showRing) tr(R.string.docklet_model_and_reasoning_settings_context, ctxPercent) else tr(R.string.docklet_model_and_reasoning_settings),
                    tint = when {
                        isThinkingActive -> thinkingAccent
                        nonDefaultMode -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.secondary
                    },
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
fun ThinkingEffortSlider(
    levels: List<String>,
    selectedLevel: String,
    onSelectLevel: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (levels.isEmpty()) return
    val isDark = DockletThemeExtras.colors.isDark
    val hairlineColor = DockletThemeExtras.colors.hairline
    val spectrumColors = remember(isDark) { aiPrismSpectrumColors(isDark) }
    val view = LocalView.current
    val maxIdx = (levels.size - 1).coerceAtLeast(0)

    val effectiveSelected = remember(levels, selectedLevel) {
        clampThinkingLevel(selectedLevel, levels)
    }
    val selectedIdx = remember(levels, effectiveSelected) {
        levels.indexOfFirst { it.equals(effectiveSelected.trim(), ignoreCase = true) }
            .let { if (it >= 0) it else 0 }
    }

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var lastHapticIdx by remember { mutableIntStateOf(selectedIdx) }

    LaunchedEffect(levels, selectedIdx) {
        if (!isDragging) {
            lastHapticIdx = selectedIdx
        }
    }

    val currentLevels by rememberUpdatedState(levels)
    val currentOnSelectLevel by rememberUpdatedState(onSelectLevel)

    val committedFraction = when {
        levels.size == 1 -> if (isOffThinkingLevel(levels.first())) 0f else 1f
        maxIdx == 0 -> 0f
        else -> selectedIdx.coerceIn(0, maxIdx).toFloat() / maxIdx.toFloat()
    }
    val targetFraction = if (isDragging) dragFraction else committedFraction
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = if (isDragging) {
            spring(stiffness = Spring.StiffnessHigh)
        } else {
            spring(dampingRatio = 0.72f, stiffness = 560f)
        },
        label = "thinkingEffortFraction",
    )

    val liveIdx = if (isDragging) {
        if (levels.size <= 1) 0 else (dragFraction * maxIdx).roundToInt().coerceIn(0, maxIdx)
    } else {
        selectedIdx.coerceIn(0, maxIdx)
    }
    val liveLevel = levels[liveIdx]
    val liveIsOff = isOffThinkingLevel(liveLevel)
    val dragKnobScale by animateFloatAsState(
        targetValue = if (isDragging) 1.12f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "thinkingKnobScale",
    )
    val animatedTrackHeightDp by animateDpAsState(
        targetValue = if (isDragging) 12.dp else 10.dp,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "thinkingTrackHeight",
    )
    val dragLiftDp by animateDpAsState(
        targetValue = if (isDragging) 3.dp else 1.5.dp,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "thinkingKnobLift",
    )
    val badgeScale = remember { Animatable(1f) }
    var badgeInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(liveIdx) {
        if (!badgeInitialized) {
            badgeInitialized = true
        } else {
            badgeScale.snapTo(1.08f)
            badgeScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessHigh,
                ),
            )
        }
    }
    val liveAccent by animateColorAsState(
        targetValue = thinkingEffortAccentColor(liveLevel, levels, isDark),
        animationSpec = tween(durationMillis = 240),
        label = "thinkingLiveAccent",
    )

    val shimmerPhase: Float
    val auraBreath: Float
    if (liveIsOff) {
        shimmerPhase = 0f
        auraBreath = 1f
    } else {
        val shimmerTransition = rememberInfiniteTransition(label = "aiPrismAurora")
        shimmerPhase = shimmerTransition.animateFloat(
            initialValue = -0.45f,
            targetValue = 1.45f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "shimmerPhase",
        ).value
        auraBreath = shimmerTransition.animateFloat(
            initialValue = 0.92f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3200, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "auraBreath",
        ).value
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = tr(R.string.docklet_reasoning_effort),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Surface(
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = badgeScale.value
                        scaleY = badgeScale.value
                    }
                    .semantics(mergeDescendants = true) {}
                    .testTag("settings_sheet_thinking_badge"),
                shape = RoundedCornerShape(999.dp),
                color = liveAccent.copy(alpha = if (liveIsOff) 0.08f else if (isDark) 0.14f else 0.11f),
                border = BorderStroke(
                    width = 0.75.dp,
                    color = liveAccent.copy(alpha = if (liveIsOff) 0.24f else 0.42f),
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Canvas(modifier = Modifier.size(6.dp)) {
                        drawCircle(
                            color = liveAccent.copy(alpha = if (liveIsOff) 0.55f else 0.95f),
                            radius = size.minDimension / 2f,
                        )
                    }
                    Text(
                        text = liveLevel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = liveAccent,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("settings_sheet_thinking_slider")
                .semantics {
                    if (maxIdx > 0) {
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            current = selectedIdx.coerceIn(0, maxIdx).toFloat(),
                            range = 0f..maxIdx.toFloat(),
                            steps = (levels.size - 2).coerceAtLeast(0),
                        )
                        setProgress { value ->
                            val idx = value.roundToInt().coerceIn(0, maxIdx)
                            DockletHaptics.detent(view)
                            onSelectLevel(levels[idx])
                            true
                        }
                    }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val lvls = currentLevels
                        if (lvls.isEmpty()) return@awaitEachGesture
                        val localMaxIdx = (lvls.size - 1).coerceAtLeast(0)
                        val thumbW = 16.dp.toPx()
                        val trackInset = 10.dp.toPx()
                        val trackLeft = trackInset + thumbW / 2f
                        val trackRight = (size.width.toFloat() - trackInset - thumbW / 2f).coerceAtLeast(trackLeft + 1f)
                        val usableW = (trackRight - trackLeft).coerceAtLeast(1f)
                        fun xToF(x: Float): Float = ((x - trackLeft) / usableW).coerceIn(0f, 1f)
                        fun fToIdx(f: Float): Int =
                            if (localMaxIdx <= 0) 0 else (f * localMaxIdx).roundToInt().coerceIn(0, localMaxIdx)

                        down.consume()
                        var latestFraction = xToF(down.position.x)
                        isDragging = true
                        dragFraction = latestFraction
                        val startIdx = fToIdx(latestFraction)
                        if (startIdx != lastHapticIdx) {
                            DockletHaptics.detent(view)
                            lastHapticIdx = startIdx
                        } else {
                            DockletHaptics.tick(view)
                        }

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            change.consume()
                            latestFraction = xToF(change.position.x)
                            dragFraction = latestFraction
                            val nearest = fToIdx(latestFraction)
                            if (nearest != lastHapticIdx) {
                                DockletHaptics.detent(view)
                                lastHapticIdx = nearest
                            }
                        }

                        val finalIdx = fToIdx(latestFraction)
                        val snappedFraction = if (localMaxIdx <= 0) 0f else finalIdx.toFloat() / localMaxIdx.toFloat()
                        if (abs(latestFraction - snappedFraction) > 0.04f) {
                            DockletHaptics.tick(view)
                        }
                        lastHapticIdx = finalIdx
                        dragFraction = snappedFraction
                        isDragging = false
                        currentOnSelectLevel(lvls[finalIdx])
                    }
                },
        ) {
            val grooveBg = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f)
            val thumbCore = if (isDark) Color(0xFFF1F5F9) else Color.White
            val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

            Canvas(modifier = Modifier.fillMaxSize()) {
                val thumbW = 16.dp.toPx()
                val thumbH = 18.dp.toPx()
                val trackH = animatedTrackHeightDp.toPx()
                val trackInset = 10.dp.toPx()
                val trackLeft = trackInset + thumbW / 2f
                val trackRight = (size.width - trackInset - thumbW / 2f).coerceAtLeast(trackLeft + 1f)
                val usableW = (trackRight - trackLeft).coerceAtLeast(1f)
                val centerY = size.height / 2f
                val thumbCx = trackLeft + usableW * animatedFraction

                val barLeft = trackLeft - thumbW / 2f
                val barRight = trackRight + thumbW / 2f
                val barW = (barRight - barLeft).coerceAtLeast(1f)
                val barTop = centerY - trackH / 2f
                val barRadius = CornerRadius(trackH / 2f, trackH / 2f)

                val fullSpectrumBrush = Brush.horizontalGradient(
                    colors = spectrumColors,
                    startX = barLeft,
                    endX = barRight,
                )

                // Soft organic ambient glow (smooth radial falloff instead of stepped rectangles).
                if (!liveIsOff && thumbCx > barLeft + 2.dp.toPx()) {
                    val intensity = (0.45f + 0.55f * animatedFraction) * auraBreath * (if (isDragging) 1.15f else 1f)
                    val activeSpan = (thumbCx - barLeft).coerceAtLeast(1f)
                    val trailCenterX = barLeft + activeSpan * 0.62f
                    val trailRadius = (activeSpan * 0.55f + 16.dp.toPx()).coerceAtMost(size.width * 0.55f)
                    val trailPeak = (if (isDark) 0.14f else 0.08f) * intensity
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to liveAccent.copy(alpha = trailPeak.coerceIn(0f, 0.22f)),
                            0.55f to liveAccent.copy(alpha = (trailPeak * 0.35f).coerceIn(0f, 0.10f)),
                            1f to Color.Transparent,
                            center = Offset(trailCenterX, centerY),
                            radius = trailRadius,
                        ),
                        radius = trailRadius,
                        center = Offset(trailCenterX, centerY),
                    )

                    val knobHaloRadius = (20.dp.toPx() + 10.dp.toPx() * animatedFraction) * (if (isDragging) 1.18f else 1f)
                    val haloPeak = (if (isDark) 0.26f else 0.15f) * intensity
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to liveAccent.copy(alpha = haloPeak.coerceIn(0f, 0.34f)),
                            0.45f to liveAccent.copy(alpha = (haloPeak * 0.38f).coerceIn(0f, 0.14f)),
                            0.80f to liveAccent.copy(alpha = (haloPeak * 0.10f).coerceIn(0f, 0.04f)),
                            1f to Color.Transparent,
                            center = Offset(thumbCx, centerY),
                            radius = knobHaloRadius,
                        ),
                        radius = knobHaloRadius,
                        center = Offset(thumbCx, centerY),
                    )
                }

                // Minimal recessed groove with whisper-thin hairline edge.
                drawRoundRect(
                    color = grooveBg,
                    topLeft = Offset(barLeft, barTop),
                    size = Size(barW, trackH),
                    cornerRadius = barRadius,
                )
                drawRoundRect(
                    color = hairlineColor.copy(alpha = if (isDark) 0.55f else 0.7f),
                    topLeft = Offset(barLeft, barTop),
                    size = Size(barW, trackH),
                    cornerRadius = barRadius,
                    style = Stroke(width = 0.5.dp.toPx()),
                )

                // Sleek active prism fill + subtle silk shimmer clipped strictly inside the track.
                if (!liveIsOff && thumbCx > barLeft + 2.dp.toPx()) {
                    clipRect(left = barLeft, top = barTop, right = thumbCx, bottom = barTop + trackH) {
                        drawRoundRect(
                            brush = fullSpectrumBrush,
                            topLeft = Offset(barLeft, barTop),
                            size = Size(barW, trackH),
                            cornerRadius = barRadius,
                        )
                        val shimmerW = (barW * 0.52f).coerceAtLeast(64.dp.toPx())
                        val shimmerCenter = barLeft + barW * shimmerPhase
                        val shimmerAlpha = if (isDark) 0.16f else 0.22f
                        val shimmerBrush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = shimmerAlpha),
                                Color.Transparent,
                            ),
                            startX = shimmerCenter - shimmerW / 2f,
                            endX = shimmerCenter + shimmerW / 2f,
                        )
                        drawRoundRect(
                            brush = shimmerBrush,
                            topLeft = Offset(barLeft, barTop),
                            size = Size(barW, trackH),
                            cornerRadius = barRadius,
                        )
                        drawLine(
                            color = Color.White.copy(alpha = if (isDark) 0.20f else 0.28f),
                            start = Offset(barLeft + trackH * 0.5f, barTop + 1.dp.toPx()),
                            end = Offset((thumbCx - 2.dp.toPx()).coerceAtLeast(barLeft + trackH * 0.5f), barTop + 1.dp.toPx()),
                            strokeWidth = 0.75.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }

                // Subtle circular detent dots along the track (fade out under the knob).
                val dotRadius = 1.6.dp.toPx()
                for (i in levels.indices) {
                    val f = if (maxIdx == 0) 0f else i.toFloat() / maxIdx.toFloat()
                    val tx = trackLeft + usableW * f
                    val distToKnob = abs(tx - thumbCx)
                    if (distToKnob < thumbW * 0.72f) continue
                    val onActiveSide = !liveIsOff && tx < thumbCx
                    drawCircle(
                        color = if (onActiveSide) {
                            Color.White.copy(alpha = 0.55f)
                        } else {
                            onSurfaceVariant.copy(alpha = if (isDark) 0.35f else 0.30f)
                        },
                        radius = dotRadius,
                        center = Offset(tx, centerY),
                    )
                }

                // Slim integrated pill thumb closely matched to track thickness.
                val drawW = thumbW * dragKnobScale
                val drawH = thumbH * dragKnobScale
                val knobLeft = thumbCx - drawW / 2f
                val knobTop = centerY - drawH / 2f
                val knobRadius = CornerRadius(drawW / 2f, drawW / 2f)
                drawRoundRect(
                    color = Color.Black.copy(alpha = if (isDark) 0.36f else 0.14f),
                    topLeft = Offset(knobLeft, knobTop + dragLiftDp.toPx()),
                    size = Size(drawW, drawH),
                    cornerRadius = knobRadius,
                )
                drawRoundRect(
                    color = thumbCore,
                    topLeft = Offset(knobLeft, knobTop),
                    size = Size(drawW, drawH),
                    cornerRadius = knobRadius,
                )
                drawRoundRect(
                    color = if (liveIsOff) onSurfaceVariant.copy(alpha = 0.45f) else liveAccent.copy(alpha = 0.90f),
                    topLeft = Offset(knobLeft, knobTop),
                    size = Size(drawW, drawH),
                    cornerRadius = knobRadius,
                    style = Stroke(width = if (isDragging) 1.8.dp.toPx() else 1.4.dp.toPx()),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_sheet_thinking"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            levels.forEachIndexed { idx, level ->
                val isSelected = idx == liveIdx
                val align = when (idx) {
                    0 -> Alignment.CenterStart
                    levels.lastIndex -> Alignment.CenterEnd
                    else -> Alignment.Center
                }
                val labelInteraction = remember(level) { MutableInteractionSource() }
                val labelPressed by labelInteraction.collectIsPressedAsState()
                var labelHapticFired by remember(level) { mutableStateOf(false) }
                LaunchedEffect(labelPressed) {
                    if (labelPressed) {
                        DockletHaptics.detent(view)
                        labelHapticFired = true
                    }
                }
                val labelScale by animateFloatAsState(
                    targetValue = if (labelPressed) 0.90f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessHigh,
                    ),
                    label = "thinkingLabelScale_$idx",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 40.dp)
                        .graphicsLayer {
                            scaleX = labelScale
                            scaleY = labelScale
                        }
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            interactionSource = labelInteraction,
                            indication = ripple(bounded = true),
                        ) {
                            if (!labelHapticFired) {
                                DockletHaptics.detent(view)
                            }
                            labelHapticFired = false
                            lastHapticIdx = idx
                            onSelectLevel(level)
                        }
                        .testTag("thinking_level_${level.lowercase()}")
                        .padding(horizontal = 2.dp),
                    contentAlignment = align,
                ) {
                    Text(
                        text = level,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (isSelected) liveAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
