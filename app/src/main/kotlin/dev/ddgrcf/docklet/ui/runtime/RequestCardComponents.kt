package dev.ddgrcf.docklet.ui.runtime

import dev.ddgrcf.docklet.ui.DockletHaptics
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import kotlinx.coroutines.delay

@Composable
internal fun DockedCardBtwPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extras = DockletThemeExtras.colors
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
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "dockedBtwPillScale",
    )

    Surface(
        onClick = {
            if (!hapticFiredOnPress) {
                DockletHaptics.click(view)
            }
            hapticFiredOnPress = false
            onClick()
        },
        interactionSource = interactionSource,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, extras.hairline),
        modifier = modifier.graphicsLayer {
            scaleX = pressScale
            scaleY = pressScale
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.QuestionAnswer,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = tr(R.string.docklet_aside),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
internal fun RequestCountdown(deadlineMs: Long?) {
    if (deadlineMs == null) return
    var left by remember(deadlineMs) { mutableStateOf(deadlineMs - System.currentTimeMillis()) }
    LaunchedEffect(deadlineMs) {
        while (left > 0) {
            delay(left.coerceAtMost(1000L))
            left = deadlineMs - System.currentTimeMillis()
        }
    }
    val seconds = (left.coerceAtLeast(0) + 999) / 1000
    val urgent = seconds <= 10
    Surface(
        shape = RoundedCornerShape(50),
        color = if (urgent) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
    ) {
        Text(
            if (seconds == 0L) tr(R.string.docklet_ended) else "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}",
            style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = "tnum",
            ),
            color = if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}
