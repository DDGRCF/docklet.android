package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map

/** 仅装饰普通行内文字。代码、已有链接及其目标始终保持解析器原本的语义。 */
internal val LocalMarkdownInlineText = androidx.compose.runtime.compositionLocalOf<((String) -> AnnotatedString)?> { null }

@Composable
internal fun MarkdownContent(
    md: String,
    textColor: Color,
    onCopyCode: (String) -> Unit,
    selectionEnabled: Boolean = true,
    onLinkClick: ((String) -> Unit)? = null,
    mediaLinkTargets: Map<String, String> = emptyMap(),
    workspaceCwd: String = "",
    htmlSession: HtmlSession? = null,
    streaming: Boolean = false,
    cacheDocument: Boolean = true,
) {
    val blocks = remember(md, cacheDocument) {
        if (cacheDocument) RenderCaches.getOrParseMarkdown(md) else parseMarkdownBlocks(md)
    }
    if (blocks.isEmpty()) return
    // Every link must go through [MarkdownLinkHandler]: the default Compose UriHandler would turn
    // an agent-written `file:///…` into a system Intent and crash the app.
    val context = LocalContext.current
    val handler = LocalMarkdownLinkHandler.current ?: DefaultMarkdownLinkHandler
    val click = onLinkClick ?: remember(handler) {
        { url: String -> handler.open(context, url) }
    }
    // One selection container for the whole message. Giving every paragraph, list item and code
    // block its own container made a drag that spanned blocks highlight only the block the
    // gesture started in, so the middle of a selection looked unselected.
    if (selectionEnabled) {
        SelectionContainer {
            MarkdownBlocks(
                blocks = blocks,
                textColor = textColor,
                onCopyCode = onCopyCode,
                selectionEnabled = false,
                onLinkClick = click,
                mediaLinkTargets = mediaLinkTargets,
                workspaceCwd = workspaceCwd,
                htmlSession = htmlSession,
                streaming = streaming,
            )
        }
    } else {
        MarkdownBlocks(
            blocks = blocks,
            textColor = textColor,
            onCopyCode = onCopyCode,
            selectionEnabled = false,
            onLinkClick = click,
            mediaLinkTargets = mediaLinkTargets,
            workspaceCwd = workspaceCwd,
            htmlSession = htmlSession,
            streaming = streaming,
        )
    }
}

/**
 * Wraps [content] in a [SelectionContainer] only when selection is on.
 *
 * A selectable text block takes focus on touch: tapping the growing body of a streaming answer
 * moved focus off the follow-up input and closed the keyboard.
 */
@Composable
private fun MaybeSelection(
    enabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (enabled) {
        SelectionContainer(modifier = modifier, content = content)
    } else {
        Box(modifier = modifier, content = { content() })
    }
}

@Composable
internal fun MarkdownBlocks(
    blocks: List<MdBlock>,
    textColor: Color,
    onCopyCode: (String) -> Unit,
    nested: Boolean = false,
    selectionEnabled: Boolean = true,
    onLinkClick: ((String) -> Unit)? = null,
    mediaLinkTargets: Map<String, String> = emptyMap(),
    workspaceCwd: String = "",
    htmlSession: HtmlSession? = null,
    streaming: Boolean = false,
) {
    val decorate = LocalMarkdownInlineText.current
    val extras = DockletThemeExtras.colors
    val codeBg = extras.codeBg
    val codeFg = extras.codeText
    val linkColor = MaterialTheme.colorScheme.secondary
    val highlightBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    val preview = LocalMarkdownLinkHandler.current?.webPreview
    Column(verticalArrangement = Arrangement.spacedBy(if (nested) 8.dp else 14.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Paragraph -> {
                    val spans = remember(block.spans, preview != null) {
                        if (preview == null) block.spans else linkWebPreviews(block.spans)
                    }
                    val target = remember(spans, preview != null) {
                        if (preview != null) spans.singleOrNull()?.linkUrl?.let { dev.ddgrcf.docklet.data.WebPreviewTarget.parse(it) }
                        else null
                    }
                    if (preview != null && target != null) {
                        WebPreviewCard(preview, target)
                        return@forEach
                    }
                    val styled = remember(spans, codeBg, codeFg, linkColor, highlightBg, mediaLinkTargets, workspaceCwd, decorate, onLinkClick) {
                        spansToAnnotatedString(
                            spans, codeBg, codeFg, linkColor, highlightBg, onLinkClick,
                            mediaLinkTargets = mediaLinkTargets,
                            workspaceCwd = workspaceCwd, decorate = decorate,
                        )
                    }
                    MaybeSelection(enabled = selectionEnabled) {
                        Text(
                            text = styled,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = if (nested) 15.sp else 16.sp,
                                lineHeight = if (nested) 24.sp else 26.sp,
                                letterSpacing = 0.1.sp,
                            ),
                            color = textColor,
                        )
                    }
                }
                is MdBlock.Heading -> {
                    val styled = remember(block.spans, block.level, codeBg, codeFg, linkColor, highlightBg, mediaLinkTargets, workspaceCwd, decorate) {
                        spansToAnnotatedString(
                            block.spans, codeBg, codeFg, linkColor, highlightBg, onLinkClick,
                            mediaLinkTargets = mediaLinkTargets,
                            workspaceCwd = workspaceCwd, decorate = decorate,
                        )
                    }
                    val fontSize = when (block.level) {
                        1 -> 23.sp
                        2 -> 20.sp
                        3 -> 18.sp
                        4 -> 17.sp
                        5 -> 16.sp
                        else -> 15.sp
                    }
                    MaybeSelection(enabled = selectionEnabled) {
                        Text(
                            text = styled,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = fontSize,
                                lineHeight = fontSize * 1.35f,
                                fontWeight = if (block.level <= 1) FontWeight.Bold else FontWeight.SemiBold,
                            ),
                            color = textColor,
                        )
                    }
                }
                is MdBlock.Code -> if (htmlSession != null && block.lang.equals("html-preview", true)) {
                    androidx.compose.foundation.text.selection.DisableSelection {
                        HtmlPreviewCard(htmlSession, block, streaming) { onCopyCode(block.code) }
                    }
                } else CodeBlockCard(
                    lang = block.lang,
                    code = block.code,
                    onCopy = { onCopyCode(block.code) },
                    selectionEnabled = selectionEnabled,
                )
                is MdBlock.Quote -> {
                    val stripe = MaterialTheme.colorScheme.outline
                    // 引用中可以嵌入需要二次组合的预览，按内容实际高度画线。
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 2.dp).drawBehind {
                            val width = 3.dp.toPx()
                            val x = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) {
                                width / 2
                            } else size.width - width / 2
                            drawLine(stripe, androidx.compose.ui.geometry.Offset(x, 0f),
                                androidx.compose.ui.geometry.Offset(x, size.height), width)
                        }.padding(start = 15.dp),
                    ) {
                        MarkdownBlocks(
                            blocks = block.blocks,
                            textColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            onCopyCode = onCopyCode,
                            nested = true,
                            selectionEnabled = selectionEnabled,
                            onLinkClick = onLinkClick,
                            mediaLinkTargets = mediaLinkTargets,
                            workspaceCwd = workspaceCwd,
                            htmlSession = htmlSession,
                            streaming = streaming,
                        )
                    }
                }
                is MdBlock.Bullets -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    block.items.forEach { item ->
                        val styled = remember(item.spans, codeBg, codeFg, linkColor, highlightBg, mediaLinkTargets, workspaceCwd, decorate) {
                            spansToAnnotatedString(
                                item.spans, codeBg, codeFg, linkColor, highlightBg, onLinkClick,
                                mediaLinkTargets = mediaLinkTargets,
                                workspaceCwd = workspaceCwd, decorate = decorate,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (item.depth * 16).dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = when (item.checkbox) {
                                    true -> "☑"
                                    false -> "☐"
                                    null -> item.marker
                                },
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 14.sp,
                                    lineHeight = 24.sp,
                                    fontFamily = if (item.ordered || item.checkbox != null) FontFamily.Default else FontFamily.Monospace,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.widthIn(min = 20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            MaybeSelection(enabled = selectionEnabled, modifier = Modifier.weight(1f)) {
                                Text(
                                    text = styled,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = 16.sp,
                                        lineHeight = 24.sp,
                                        letterSpacing = 0.1.sp,
                                    ),
                                    color = textColor,
                                )
                            }
                        }
                    }
                }
                is MdBlock.Table -> MarkdownTableBlock(
                    table = block,
                    codeBg = codeBg,
                    codeText = codeFg,
                    linkColor = linkColor,
                    highlightBg = highlightBg,
                    selectionEnabled = selectionEnabled,
                    onLinkClick = onLinkClick,
                    mediaLinkTargets = mediaLinkTargets,
                    workspaceCwd = workspaceCwd,
                )
                MdBlock.Divider -> HairlineDivider()
                is MdBlock.Html -> CodeBlockCard(
                    lang = if (isSvgBlock("", block.raw)) "svg" else "html",
                    code = block.raw,
                    onCopy = { onCopyCode(block.raw) },
                    selectionEnabled = selectionEnabled,
                )
            }
        }
    }
}

@Composable
private fun MarkdownTableBlock(
    table: MdBlock.Table,
    codeBg: Color,
    codeText: Color,
    linkColor: Color,
    highlightBg: Color,
    selectionEnabled: Boolean = true,
    onLinkClick: ((String) -> Unit)? = null,
    mediaLinkTargets: Map<String, String> = emptyMap(),
    workspaceCwd: String = "",
) {
    val extras = DockletThemeExtras.colors
    val colCount = table.header.size.coerceAtLeast(1)
    val columnWidth = when {
        colCount <= 1 -> 240.dp
        colCount == 2 -> 196.dp
        colCount == 3 -> 164.dp
        else -> 140.dp
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, extras.hairline),
    ) {
        MaybeSelection(enabled = selectionEnabled) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                Row(
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainer),
                ) {
                    table.header.forEach { cell ->
                        TableCell(
                            spans = cell,
                            codeBg = codeBg,
                            codeText = codeText,
                            linkColor = linkColor,
                            highlightBg = highlightBg,
                            columnWidth = columnWidth,
                            header = true,
                            onLinkClick = onLinkClick,
                            mediaLinkTargets = mediaLinkTargets,
                            workspaceCwd = workspaceCwd,
                        )
                    }
                }
                table.rows.forEach { row ->
                    HairlineDivider()
                    Row {
                        for (c in 0 until colCount) {
                            TableCell(
                                spans = row.getOrElse(c) { emptyList() },
                                codeBg = codeBg,
                                codeText = codeText,
                                linkColor = linkColor,
                                highlightBg = highlightBg,
                                columnWidth = columnWidth,
                                header = false,
                                onLinkClick = onLinkClick,
                                mediaLinkTargets = mediaLinkTargets,
                                workspaceCwd = workspaceCwd,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TableCell(
    spans: List<MdSpan>,
    codeBg: Color,
    codeText: Color,
    linkColor: Color,
    highlightBg: Color,
    columnWidth: Dp,
    header: Boolean,
    onLinkClick: ((String) -> Unit)? = null,
    mediaLinkTargets: Map<String, String> = emptyMap(),
    workspaceCwd: String = "",
) {
    val decorate = LocalMarkdownInlineText.current
    val styled = remember(spans, codeBg, codeText, linkColor, highlightBg, mediaLinkTargets, workspaceCwd, decorate) {
        spansToAnnotatedString(
            spans, codeBg, codeText, linkColor, highlightBg, onLinkClick,
            mediaLinkTargets = mediaLinkTargets,
            workspaceCwd = workspaceCwd, decorate = decorate,
        )
    }
    Text(
        text = styled,
        style = if (header) {
            MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        } else {
            MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp)
        },
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .width(columnWidth)
            .padding(horizontal = 12.dp, vertical = if (header) 9.dp else 8.dp),
    )
}

private fun spansToAnnotatedString(
    spans: List<MdSpan>,
    codeBg: Color,
    codeFg: Color,
    linkColor: Color,
    highlightBg: Color,
    onLinkClick: ((String) -> Unit)? = null,
    mediaLinkTargets: Map<String, String> = emptyMap(),
    workspaceCwd: String = "",
    decorate: ((String) -> AnnotatedString)? = null,
): AnnotatedString = buildAnnotatedString {
    spans.forEach { span ->
        if (span.text.isEmpty()) return@forEach
        val style = SpanStyle(
            fontWeight = if (span.bold) FontWeight.SemiBold else null,
            fontStyle = if (span.italic) FontStyle.Italic else null,
            textDecoration = when {
                span.strike -> TextDecoration.LineThrough
                span.linkUrl != null -> TextDecoration.Underline
                else -> null
            },
            fontFamily = if (span.code) FontFamily.Monospace else null,
            fontSize = if (span.code) 14.sp else TextUnit.Unspecified,
            background = when {
                span.code -> codeBg
                span.highlight -> highlightBg
                else -> Color.Unspecified
            },
            color = when {
                span.linkUrl != null -> linkColor
                span.code -> codeFg
                else -> Color.Unspecified
            },
        )
        val url = span.linkUrl
        if (url == null) {
            withStyle(style) {
                if (decorate != null && !span.code) append(decorate(span.text)) else append(span.text)
            }
        } else {
            // A path the turn already renders as a media card must not become a second
            // entry point: first mention jumps to the card, repeats render as plain text.
            // Unresolvable local paths render muted instead of dead links. Long path
            // link text collapses to the basename.
            val linkKind = classifyLink(url, workspaceCwd)
            val targetKey = normalizeMediaKey(url)
            val mediaTarget = mediaLinkTargets[targetKey] ?: mediaLinkTargets[pathBasename(targetKey)]
            val displayText = if (
                (span.text == url || span.text == fileLinkPath(url)) &&
                (linkKind is LinkKind.WorkspaceFile || linkKind is LinkKind.AbsoluteFile)
            ) {
                pathBasename(targetKey)
            } else {
                span.text
            }
            when {
                mediaTarget != null -> {
                    withLink(
                        LinkAnnotation.Url(
                            url = "docklet-media://$mediaTarget",
                            styles = TextLinkStyles(style = style.copy(fontWeight = FontWeight.SemiBold)),
                            linkInteractionListener = onLinkClick?.let { cb ->
                                androidx.compose.ui.text.LinkInteractionListener { cb("docklet-media://$mediaTarget") }
                            },
                        ),
                    ) {
                        withStyle(style) { append(displayText) }
                    }
                }
                linkKind is LinkKind.UnresolvableLocal -> {
                    withStyle(style.copy(textDecoration = null, color = codeFg.copy(alpha = 0.65f))) { append(displayText) }
                }
                linkKind is LinkKind.AbsoluteFile -> {
                    // Outside the session workspace: muted but still tappable — the bridge
                    // may accept it when the path lives in another configured workspace.
                    val mutedStyle = style.copy(textDecoration = null, color = codeFg.copy(alpha = 0.65f))
                    withLink(
                        LinkAnnotation.Url(
                            url = url,
                            styles = TextLinkStyles(style = mutedStyle),
                            linkInteractionListener = onLinkClick?.let { cb ->
                                androidx.compose.ui.text.LinkInteractionListener { cb(url) }
                            },
                        ),
                    ) {
                        withStyle(mutedStyle) { append(displayText) }
                    }
                }
                else -> {
                    withLink(
                        LinkAnnotation.Url(
                            url = url,
                            styles = TextLinkStyles(style = style),
                            linkInteractionListener = onLinkClick?.let { cb ->
                                androidx.compose.ui.text.LinkInteractionListener { cb(url) }
                            },
                        ),
                    ) {
                        withStyle(style) { append(displayText) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeBlockCard(
    lang: String,
    code: String,
    onCopy: () -> Unit,
    selectionEnabled: Boolean = true,
) {
    val extras = DockletThemeExtras.colors
    var copiedRecently by remember { mutableStateOf(false) }
    val canPreviewHtml = remember(lang, code) { isPreviewableHtmlBlock(lang, code) }
    var showHtmlPreview by remember { mutableStateOf(false) }
    val mermaidDiagram = remember(lang, code) {
        if (lang.equals("mermaid", ignoreCase = true)) parseMermaid(code) else null
    }
    var showMermaidSource by remember(code) { mutableStateOf(false) }
    var showMermaidFullscreen by remember { mutableStateOf(false) }
    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(1500)
            copiedRecently = false
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = extras.codeBg,
        border = if (extras.isDark) null else BorderStroke(0.5.dp, extras.codeBorder),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(extras.codeHeaderBg)
                    .padding(start = 14.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = lang.ifBlank { "code" },
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (mermaidDiagram != null) {
                        Row(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { showMermaidSource = !showMermaidSource }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = tr(if (showMermaidSource) R.string.docklet_preview else R.string.docklet_source),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                onCopy()
                                copiedRecently = true
                            }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = if (copiedRecently) Icons.Rounded.Check else ActionIcons.Copy,
                            contentDescription = null,
                            tint = if (copiedRecently) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = if (copiedRecently) tr(R.string.docklet_copied)
                            else if (canPreviewHtml || mermaidDiagram != null) tr(R.string.docklet_copy_source)
                            else tr(R.string.docklet_copy_code),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (copiedRecently) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (canPreviewHtml) {
                DocumentThumbnail(lang, code) { showHtmlPreview = true }
            } else if (mermaidDiagram != null && !showMermaidSource) {
                MermaidDiagramView(
                    diagram = mermaidDiagram,
                    onOpenFullscreen = { showMermaidFullscreen = true },
                )
            } else {
                val highlighted = remember(code, lang, extras.isDark) {
                    RenderCaches.getOrHighlightCode(code, lang, extras.isDark) {
                        highlightCode(code, lang, extras.isDark)
                    }
                }
                MaybeSelection(enabled = selectionEnabled) {
                    Text(
                        text = highlighted,
                        color = extras.codeText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
            }
        }
    }
    if (showHtmlPreview) {
        HtmlPreviewDialog(
            lang = lang,
            code = code,
            onCopy = {
                onCopy()
                copiedRecently = true
            },
            onDismiss = { showHtmlPreview = false },
        )
    }
    if (showMermaidFullscreen && mermaidDiagram != null) {
        MermaidFullscreenDialog(
            diagram = mermaidDiagram,
            source = code,
            onCopy = {
                onCopy()
                copiedRecently = true
            },
            onDismiss = { showMermaidFullscreen = false },
        )
    }
}

private val CODE_KEYWORDS = setOf(
    "fun", "val", "var", "class", "interface", "object", "data", "sealed", "enum",
    "if", "else", "when", "for", "while", "do", "return", "break", "continue",
    "suspend", "inline", "override", "private", "internal", "public", "open",
    "import", "package", "try", "catch", "finally", "throw", "true", "false", "null",
    "func", "type", "struct", "chan", "go", "defer", "select", "range", "nil", "map",
    "const", "let", "async", "await", "export", "from", "function", "typeof", "undefined",
    "def", "lambda", "with", "yield", "None", "True", "False", "pass", "raise", "and", "or", "not",
    "fn", "impl", "trait", "pub", "mut", "match", "use", "mod", "local", "then", "end",
    "SELECT", "FROM", "WHERE", "INSERT", "INTO", "VALUES", "CREATE", "TABLE", "DELETE", "UPDATE",
)

internal fun highlightCode(
    code: String,
    lang: String,
    isDark: Boolean,
): AnnotatedString {
    val kwColor = if (isDark) Color(0xFFFF7B72) else Color(0xFFCF222E)
    val strColor = if (isDark) Color(0xFFA5D6FF) else Color(0xFF0A3069)
    val commentColor = if (isDark) Color(0xFF8B949E) else Color(0xFF57606A)
    val numColor = if (isDark) Color(0xFF79C0FF) else Color(0xFF0550AE)
    val annColor = if (isDark) Color(0xFFD2A8FF) else Color(0xFF6639BA)
    val l = lang.lowercase()
    val hashComment = l in setOf("py", "python", "sh", "bash", "zsh", "yaml", "yml", "toml", "rb", "ruby", "conf")
    val dashComment = l in setOf("sql", "lua")

    return buildAnnotatedString {
        var i = 0
        val n = code.length
        while (i < n) {
            val c = code[i]
            // Line comments
            if ((c == '/' && i + 1 < n && code[i + 1] == '/') ||
                (hashComment && c == '#') ||
                (dashComment && c == '-' && i + 1 < n && code[i + 1] == '-')
            ) {
                val end = code.indexOf('\n', i).let { if (it < 0) n else it }
                withStyle(SpanStyle(color = commentColor, fontStyle = FontStyle.Italic)) {
                    append(code.substring(i, end))
                }
                i = end
                continue
            }
            // String literals
            if (c == '"' || c == '\'' || c == '`') {
                var j = i + 1
                while (j < n) {
                    if (code[j] == '\\' && j + 1 < n) {
                        j += 2
                        continue
                    }
                    if (code[j] == c) {
                        j++
                        break
                    }
                    if (code[j] == '\n' && c != '`') break
                    j++
                }
                withStyle(SpanStyle(color = strColor)) { append(code.substring(i, j)) }
                i = j
                continue
            }
            // Annotations (@...)
            if (c == '@' && i + 1 < n && code[i + 1].isLetter()) {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '_')) j++
                withStyle(SpanStyle(color = annColor)) { append(code.substring(i, j)) }
                i = j
                continue
            }
            // Numbers
            if (c.isDigit() && (i == 0 || !code[i - 1].isLetterOrDigit())) {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '_' || code[j] == '.')) j++
                withStyle(SpanStyle(color = numColor)) { append(code.substring(i, j)) }
                i = j
                continue
            }
            // Identifiers & keywords
            if (c.isLetter() || c == '_') {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '_')) j++
                val word = code.substring(i, j)
                when {
                    word in CODE_KEYWORDS -> withStyle(SpanStyle(color = kwColor, fontWeight = FontWeight.Medium)) {
                        append(word)
                    }
                    word.first().isUpperCase() -> withStyle(SpanStyle(color = numColor)) {
                        append(word)
                    }
                    else -> append(word)
                }
                i = j
                continue
            }
            append(c)
            i++
        }
    }
}

// Markdown inline rendering lives in MarkdownAst.kt (spans) and spansToAnnotatedString above.
