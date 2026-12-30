package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras

/** A user prompt whose leading `> [author]: excerpt` line is a reply to another message. */
internal data class ParsedQuotedPrompt(
    val author: String,
    val excerpt: String,
    val body: String,
)

private val QUOTED_HEADER = Regex("""^> \[([^\]\n]{1,64})\]: ?(.*)$""")

/**
 * Splits the quote off a prompt produced by `formatMessageWithQuote` so the timeline can
 * render it as a reply card instead of a plain blockquote inside the user bubble.
 * Only a single leading quote line followed by a blank line (or the end of the prompt)
 * qualifies: a free-form markdown quote typed by hand stays untouched.
 */
internal fun parseQuotedUserPrompt(raw: String): ParsedQuotedPrompt? {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("> [")) return null
    val newline = trimmed.indexOf('\n')
    val headerLine = if (newline < 0) trimmed else trimmed.substring(0, newline)
    val header = QUOTED_HEADER.matchEntire(headerLine) ?: return null
    val rest = if (newline < 0) "" else trimmed.substring(newline)
    val separator = when {
        newline < 0 -> true
        rest.startsWith("\n\n") -> true
        rest.trim().isEmpty() -> true
        else -> false
    }
    if (!separator) return null
    return ParsedQuotedPrompt(
        author = header.groupValues[1].trim(),
        excerpt = header.groupValues[2].trim(),
        body = if (newline < 0) "" else trimmed.substring(newline + 1).trim(),
    )
}

@Composable
internal fun QuotedReplyCard(
    quote: ParsedQuotedPrompt,
    onJumpToSource: (() -> Boolean)? = null,
    modifier: Modifier = Modifier,
) {
    val extras = DockletThemeExtras.colors
    var preview by remember(quote) { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = modifier.fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClickLabel = tr(R.string.docklet_view_quoted_message)) {
                if (onJumpToSource?.invoke() != true) preview = true
            }
            .height(IntrinsicSize.Min)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(accent.copy(alpha = 0.7f), RoundedCornerShape(2.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(ActionIcons.Quote, null, Modifier.size(14.dp), tint = accent)
                Text(quote.author, style = MaterialTheme.typography.labelMedium, color = accent,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (quote.excerpt.isNotEmpty()) {
                Text(quote.excerpt, style = MaterialTheme.typography.bodySmall,
                    color = extras.onUserBubble.copy(alpha = 0.75f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (preview) QuotePreviewDialog(quote.author, quote.excerpt) { preview = false }
}

/**
 * Locates the most recent chat item before [currentItemIndex] that produced [quote].
 * Compares excerpts without Markdown formatting.
 */
internal fun findQuotedSourceIndex(
    chatItems: List<ChatItem>,
    currentItemIndex: Int,
    quote: ParsedQuotedPrompt,
): Int? {
    val rawNeedle = quote.excerpt.trim().removeSuffix("…").trim()
    if (rawNeedle.isEmpty() || currentItemIndex <= 0) return null
    val normalizedNeedle = summarizeExcerpt(rawNeedle, maxChars = Int.MAX_VALUE)
    if (normalizedNeedle.isEmpty()) return null
    val shortNeedle = normalizedNeedle.take(48)
    val isUserAuthor = quote.author == "你" || quote.author.equals("you", ignoreCase = true)

    fun extractCandidates(item: ChatItem): List<String> = when (item) {
        is ChatItem.Turn -> when (val turn = item.turn) {
            is ChatTurn.User -> if (isUserAuthor) {
                val raw = turn.textParts.joinToString("\n") { it.text }.trim()
                val body = parseQuotedUserPrompt(raw)?.body ?: raw
                listOfNotNull(body.takeIf { it.isNotEmpty() })
            } else {
                emptyList()
            }
            is ChatTurn.Assistant -> if (!isUserAuthor) {
                buildList {
                    val prose = turn.textBlocks.joinToString("\n\n").trim()
                    if (prose.isNotEmpty()) add(prose)
                    turn.questions.forEach { q ->
                        if (q.question.isNotBlank()) add(q.question)
                    }
                }
            } else {
                emptyList()
            }
            is ChatTurn.SystemEvent -> emptyList()
        }
        ChatItem.Live -> emptyList()
        is ChatItem.Optimistic -> if (isUserAuthor) {
            val raw = item.message.text.trim()
            val body = parseQuotedUserPrompt(raw)?.body ?: raw
            listOfNotNull(body.takeIf { it.isNotEmpty() })
        } else {
            emptyList()
        }
    }

    var fallbackContains: Int? = null
    val upper = (currentItemIndex - 1).coerceAtMost(chatItems.lastIndex)
    for (idx in upper downTo 0) {
        val candidates = extractCandidates(chatItems[idx])
        for (raw in candidates) {
            val normalized = summarizeExcerpt(raw, maxChars = Int.MAX_VALUE)
            if (normalized.startsWith(normalizedNeedle)) return idx
            if (fallbackContains == null && (normalized.contains(normalizedNeedle) || (shortNeedle.length >= 16 && normalized.contains(shortNeedle)))) {
                fallbackContains = idx
            }
        }
    }
    return fallbackContains
}

private val EXCERPT_CODE_BLOCK_REGEX = Regex("""```[\s\S]*?```""")
private val EXCERPT_IMAGE_REGEX = Regex("""!\[([^\]]*)]\([^)]+\)""")
private val EXCERPT_LINK_REGEX = Regex("""\[([^\]]+)]\([^)]+\)""")
private val EXCERPT_LINE_PREFIX_REGEX = Regex("""^(?:#{1,6}\s+|>\s*|[-*+]\s+|\d+\.\s+)""")
private val EXCERPT_INLINE_STYLE_REGEX = Regex("""\*\*|__|~~|`""")
private val EXCERPT_ITALIC_REGEX = Regex("""(?<!\w)\*([^*\n]+)\*(?!\w)""")
private val EXCERPT_WHITESPACE_REGEX = Regex("""\s+""")

internal fun summarizeExcerpt(raw: String, maxChars: Int = 160): String {
    val clean = raw
        .replace(EXCERPT_CODE_BLOCK_REGEX, tr(R.string.docklet_code_block))
        // Image embeds are dropped from excerpts entirely; the quote banner shows the
        // real thumbnail (carried on QuotedMessage) instead of placeholder text.
        .replace(EXCERPT_IMAGE_REGEX, " ")
        .replace(EXCERPT_LINK_REGEX, "$1")
        .lines()
        .map { line ->
            var s = line.trim()
            while (EXCERPT_LINE_PREFIX_REGEX.containsMatchIn(s)) {
                s = EXCERPT_LINE_PREFIX_REGEX.replaceFirst(s, "").trimStart()
            }
            s
        }
        .filter { it.isNotEmpty() }
        .joinToString(" ")
        .replace(EXCERPT_INLINE_STYLE_REGEX, "")
        .replace(EXCERPT_ITALIC_REGEX, "$1")
        .replace(EXCERPT_WHITESPACE_REGEX, " ")
        .trim()
    return if (clean.length <= maxChars) clean else clean.take(maxChars - 1) + "…"
}
