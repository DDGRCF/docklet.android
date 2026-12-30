package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal fun parseBtwAsideMessage(raw: String): Pair<String, String>? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val quotePrefix = tr(R.string.docklet_aside_btw)
    if (trimmed.startsWith(quotePrefix)) {
        val rest = trimmed.removePrefix(quotePrefix)
        val firstNewline = rest.indexOf('\n')
        return if (firstNewline >= 0) {
            val q = rest.substring(0, firstNewline).trim()
            val body = rest.substring(firstNewline + 1).trim()
            q to body
        } else {
            rest.trim() to ""
        }
    }
    val boldPrefix = tr(R.string.docklet_aside_btw_2)
    if (trimmed.startsWith(boldPrefix)) {
        return "" to trimmed.removePrefix(boldPrefix).trim()
    }
    val plainPrefix = tr(R.string.docklet_aside_btw_3)
    if (trimmed.startsWith(plainPrefix)) {
        return "" to trimmed.removePrefix(plainPrefix).trim()
    }
    return null
}

@Composable
internal fun BtwAsideCard(
    question: String,
    answer: String,
    onCopyCode: (String) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("btw_aside_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = ActionIcons.Aside,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = tr(R.string.docklet_aside_btw_excluded_from_main_context),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (question.isNotBlank()) {
                Text(
                    text = question,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                HairlineDivider()
            }
            if (answer.isNotBlank()) {
                MarkdownContent(
                    md = answer,
                    htmlSession = LocalHtmlSession.current,
                    textColor = MaterialTheme.colorScheme.onSurface,
                    onCopyCode = onCopyCode,
                )
            }
        }
    }
}
