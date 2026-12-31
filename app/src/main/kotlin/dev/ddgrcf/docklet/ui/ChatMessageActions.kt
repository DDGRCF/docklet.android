package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun ChatTurnActionSheet(
    headerText: String,
    actions: List<Triple<ImageVector, String, () -> Unit>>,
    onDismiss: () -> Unit,
) {
    DockletSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Text(
                text = headerText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
            )
            HairlineDivider(Modifier.padding(bottom = 4.dp))
            actions.forEach { (icon, label, action) ->
                SheetActionRow(icon, label, onClick = action)
            }
        }
    }
}

internal data class AssistantTurnMenuTarget(
    val turnKey: String,
    val authorLabel: String,
    val plainText: String,
    val hasWorkLog: Boolean,
    val workLogExpanded: Boolean,
    val chainCollapsed: Boolean = false,
    val mediaThumbnailB64: String? = null,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MessageActionRow(
    shareText: String,
    copyContentDescription: String,
    quoteContentDescription: String,
    onCopy: () -> Unit,
    onQuote: (() -> Unit)?,
    afterCopy: (@Composable () -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    var confirmation by remember { mutableStateOf<Job?>(null) }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        MessageActionItem(
            icon = ActionIcons.Copy,
            label = tr(R.string.docklet_copy),
            contentDescription = copyContentDescription,
            highlighted = confirmation != null,
            confirmation = tr(R.string.docklet_copied),
            onClick = {
                onCopy()
                confirmation?.cancel()
                confirmation = scope.launch {
                    delay(1500)
                    confirmation = null
                }
            },
        )
        afterCopy?.invoke()
        if (onQuote != null) MessageActionItem(
            icon = ActionIcons.Quote,
            label = tr(R.string.docklet_quote_3),
            contentDescription = quoteContentDescription,
            highlighted = false,
            onClick = onQuote,
        )
        val context = androidx.compose.ui.platform.LocalContext.current
        val notifyUser = rememberSessionNotice()
        MessageActionItem(
            icon = ActionIcons.Share, label = tr(R.string.docklet_share), contentDescription = tr(R.string.docklet_share_response), highlighted = false,
            onClick = {
                val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, shareText)
                }
                runCatching { context.startActivity(android.content.Intent.createChooser(intent, tr(R.string.docklet_share_response))) }
                    .onFailure { notifyUser(tr(R.string.docklet_could_not_share_copy_and_send)) }
            },
        )
    }
}

@Composable
internal fun MessageActionItem(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    highlighted: Boolean,
    confirmation: String? = null,
    onClick: () -> Unit,
) {
    CompactRippleTarget(
        onClick = onClick,
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.CenterStart,
        rippleShape = RoundedCornerShape(8.dp),
        ripplePadding = PaddingValues(horizontal = 7.dp, vertical = 5.dp),
    ) {
        if (confirmation == null) {
            MessageActionLabel(icon, label, highlighted)
        } else {
            // 两种文案按实际字体一起测量，固定图标和相邻按钮的位置，只朗读当前状态。
            val progress = animateFloatAsState(
                if (highlighted) 1f else 0f, tween(DockletMotion.Control), label = "copyConfirmation",
            )
            val hidden = Modifier.clearAndSetSemantics {}
            MessageActionLabel(
                icon, label, false,
                (if (highlighted) hidden else Modifier).graphicsLayer { alpha = 1f - progress.value },
            )
            MessageActionLabel(
                Icons.Rounded.Check, confirmation, true,
                (if (highlighted) Modifier else hidden).graphicsLayer { alpha = progress.value },
            )
        }
    }
}

@Composable
private fun MessageActionLabel(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
) {
    val tint = if (highlighted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Normal,
            color = tint,
            maxLines = 1,
        )
    }
}
