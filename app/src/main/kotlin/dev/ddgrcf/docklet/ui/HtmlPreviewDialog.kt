package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import android.webkit.WebView
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras

internal fun isPreviewableHtmlBlock(lang: String, code: String): Boolean {
    val trimmed = code.trim()
    if (trimmed.isEmpty()) return false
    val l = lang.trim().lowercase()
    if (l == "html" || l == "htm" || l == "svg") return true
    if (l.isEmpty() || l == "xml") {
        val head = trimmed.take(64).lowercase()
        return head.startsWith("<!doctype html") ||
            head.startsWith("<html") ||
            head.startsWith("<svg")
    }
    return false
}

internal fun isSvgBlock(lang: String, code: String): Boolean {
    val l = lang.trim().lowercase()
    if (l == "svg") return true
    return code.trimStart().take(32).lowercase().startsWith("<svg")
}

// 保留文档声明及其前面的注释，避免 WebView 进入怪异模式。
private val doctypeTag = Regex("""<!doctype\s+html\b[^>]*>""", RegexOption.IGNORE_CASE)

internal fun htmlDoctypeEnd(html: String): Int {
    var index = 0
    while (index < html.length) {
        when {
            html[index].isWhitespace() || html[index] == '\uFEFF' -> index++
            html.startsWith("<!--", index) -> {
                val end = html.indexOf("-->", index + 4)
                if (end < 0) return 0
                index = end + 3
            }
            else -> return doctypeTag.matchAt(html, index)?.range?.last?.plus(1) ?: 0
        }
    }
    return 0
}

private val htmlRoot = Regex("""<html(?=[\s>])[^>]*>""", RegexOption.IGNORE_CASE)
private val htmlHead = Regex("""<head(?=[\s>])[^>]*>""", RegexOption.IGNORE_CASE)
private val viewportTag = Regex("""<meta\s+[^>]*\bname\s*=\s*["']?viewport(?=["'\s/>])""", RegexOption.IGNORE_CASE)

internal fun buildSandboxedHtmlDocument(
    code: String,
    isSvg: Boolean,
    isDark: Boolean,
): String {
    val trimmed = code.trim()
    val bgHex = if (isDark) "#0D1117" else "#FFFFFF"
    val fgHex = if (isDark) "#E6EDF3" else "#1F2328"
    if (!isSvg) {
        val doctypeEnd = htmlDoctypeEnd(trimmed)
        val root = htmlRoot.find(trimmed, doctypeEnd)
        if (doctypeEnd != 0 || root != null) {
            if (viewportTag.containsMatchIn(trimmed)) return trimmed
            val viewport = """<meta name="viewport" content="width=device-width, initial-scale=1.0">"""
            val rootEnd = root?.range?.last?.plus(1) ?: doctypeEnd
            val insert = htmlHead.find(trimmed, rootEnd)?.range?.last?.plus(1) ?: rootEnd
            return trimmed.substring(0, insert) + viewport + trimmed.substring(insert)
        }
    }
    val bodyStyle = if (isSvg) {
        "margin:0;padding:16px;min-height:100vh;display:flex;align-items:center;justify-content:center;background:$bgHex;color:$fgHex;box-sizing:border-box;"
    } else {
        "margin:0;padding:16px;background:$bgHex;color:$fgHex;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;line-height:1.6;box-sizing:border-box;"
    }
    return """
        <!DOCTYPE html>
        <html>
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width, initial-scale=1.0">
          <style>
            * { box-sizing: border-box; }
            img, svg, canvas, video { max-width: 100%; height: auto; }
            body { $bodyStyle }
          </style>
        </head>
        <body>
        $trimmed
        </body>
        </html>
    """.trimIndent()
}

@Composable
internal fun HtmlPreviewDialog(
    lang: String,
    code: String,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
    downloadAction: (@Composable () -> Unit)? = null,
    initialSource: Boolean = false,
    liveContent: (@Composable () -> Unit)? = null,
) {
    val extras = DockletThemeExtras.colors
    val view = LocalView.current
    val svgMode = remember(lang, code) { isSvgBlock(lang, code) }
    val dark = extras.isDark
    val structured = lang in setOf("md", "json", "csv", "tsv")
    var source by remember { mutableStateOf(initialSource) }
    var reloadGen by remember { mutableIntStateOf(0) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    val document by produceState("", code, svgMode, dark, structured) {
        if (!structured && liveContent == null) value = withContext(Dispatchers.Default) {
            offlineDocument(buildSandboxedHtmlDocument(code, svgMode, dark))
        }
    }

    val owner = rememberPreviewOwner()
    val positions = rememberSaveableStateHolder()
    androidx.compose.foundation.text.selection.DisableSelection {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        SessionNoticeLayer {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("html_preview_dialog"),
                color = MaterialTheme.colorScheme.background,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val iconTint = MaterialTheme.colorScheme.onSurfaceVariant
                        IconButton(onClick = {
                            DockletHaptics.tick(view)
                            onDismiss()
                        }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = tr(R.string.docklet_close_preview),
                                tint = iconTint,
                            )
                        }
                        Text(
                            text = when { lang == "md" -> "Markdown"; structured -> lang.uppercase(); svgMode -> "SVG"; else -> "HTML" },
                            maxLines = 1,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = {
                            DockletHaptics.tick(view)
                            source = !source
                        }) {
                            Text(if (source) tr(R.string.docklet_preview) else tr(R.string.docklet_source))
                        }
                        IconButton(onClick = {
                            DockletHaptics.tick(view)
                            onCopy()
                            copied = true
                        }) {
                            Icon(
                                imageVector = if (copied) Icons.Rounded.Check else ActionIcons.Copy,
                                contentDescription = tr(R.string.docklet_copy_source),
                                tint = if (copied) MaterialTheme.colorScheme.primary else iconTint,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        if (downloadAction != null) {
                            downloadAction()
                        } else if (!source && !structured) IconButton(onClick = {
                            DockletHaptics.tick(view)
                            reloadGen++
                        }) {
                            Icon(
                                imageVector = ActionIcons.Refresh,
                                contentDescription = tr(R.string.docklet_refresh_preview),
                                tint = iconTint,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = extras.hairline)
                    when {
                        source -> positions.SaveableStateProvider("source") { DocumentSource(code) }
                        liveContent != null -> liveContent()
                        structured -> CompositionLocalProvider(LocalPreviewOwner provides owner) {
                            positions.SaveableStateProvider("preview") { StructuredPreview(lang, code) }
                        }
                        document.isNotEmpty() -> androidx.compose.runtime.key(document, dark, reloadGen) {
                            OfflinePage(document, dark, Modifier.weight(1f).fillMaxWidth())
                        }
                    }
                }

            }
        }
    }
}
}

@Composable
private fun OfflinePage(document: String, dark: Boolean, modifier: Modifier) {
    val unavailable = tr(R.string.chat_html_unavailable)
    val color = MaterialTheme.colorScheme.onSurface.toArgb()
    AndroidView<android.view.View>(
        modifier = modifier,
        factory = { context ->
            loadOfflinePage(document) { offlineWebView(context, true, dark) }
                ?: android.widget.TextView(context).apply {
                    gravity = android.view.Gravity.CENTER
                    setTextColor(color)
                    text = unavailable
                }
        },
        onRelease = { view ->
            if (view is WebView) {
                view.stopLoading()
                view.destroy()
            }
        },
        update = {},
    )
}

internal fun loadOfflinePage(document: String, create: () -> WebView): WebView? {
    var page: WebView? = null
    return try {
        page = create()
        page.loadDataWithBaseURL("about:blank", document, "text/html", "UTF-8", null)
        page
    } catch (_: RuntimeException) {
        page?.destroy()
        null
    }
}

@Composable
internal fun DocumentSource(code: String) {
    val extras = DockletThemeExtras.colors
    val lines by produceState(emptyList<String>(), code) {
        value = withContext(Dispatchers.Default) {
            // Bound both the layout of a long line and the number of objects for newline-heavy files.
            buildList {
                var start = 0
                var rows = 0
                for (i in code.indices) {
                    if (code[i] == '\n') rows++
                    if (rows >= 32 || i - start >= 4095) {
                        add(code.substring(start, i + 1).removeSuffix("\n"))
                        start = i + 1
                        rows = 0
                    }
                }
                if (start < code.length) add(code.substring(start))
            }
        }
    }
    val hScroll = rememberScrollState()
    SelectionContainer {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .horizontalScroll(hScroll)
                .testTag("document_source"),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        ) {
            items(lines.size) { index ->
                Text(
                    text = lines[index],
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    color = extras.codeText,
                )
            }
        }
    }
}
