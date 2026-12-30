package dev.ddgrcf.docklet.ui

import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val HtmlToolbarHeight = 48.dp
private val HtmlPlaceholderHeight = 260.dp
private val HtmlMinimumHeight = 48.dp

private fun htmlViewportLimit(screenHeight: Dp): Dp =
    (screenHeight * 0.6f - HtmlToolbarHeight).coerceAtLeast(0.dp)

internal val LocalReadingHistory = compositionLocalOf { false }
internal val LocalHtmlSession = staticCompositionLocalOf<HtmlSession?> { null }

@Composable
internal fun rememberHtmlSession(bridge: String, conversation: String = ""): HtmlSession {
    val session = remember(bridge, conversation) { HtmlSession() }
    DisposableEffect(session) { onDispose { session.close() } }
    return session
}

// 会话只保留最后一次主动打开的页面。列表回收时保存的只有卡片编号，不持久化网页输入。
internal class HtmlSession {
    var active by mutableStateOf<HtmlPage?>(null)
        private set

    fun open(id: String, code: String) {
        if (active?.matches(id, code) == true) return
        close()
        active = HtmlPage(id, code)
    }

    fun close() {
        val page = active ?: return
        active = null
        page.closed = true
        page.view?.let { view ->
            (view.parent as? ViewGroup)?.removeView(view)
            view.stopLoading()
            view.destroy()
        }
    }
}

internal class HtmlPage(private val id: String, val code: String) {
    var closed = false
    var loaded by mutableStateOf(false)
    var view by mutableStateOf<WebView?>(null)
    fun matches(card: String, source: String) = id == card && code == source
}

@Composable
internal fun HtmlPreviewCard(
    session: HtmlSession,
    block: MdBlock.Code,
    streaming: Boolean = false,
    copy: () -> Unit,
) {
    val id = rememberSaveable { UUID.randomUUID().toString() }
    val ready = block.closed && block.code.isNotBlank()
    val code = block.code
    val page = session.active?.takeIf { ready && it.matches(id, code) }
    var visible by remember { mutableStateOf(false) }
    var dialog by remember(session, code, ready) { mutableStateOf(false) }
    var source by remember { mutableStateOf(false) }
    val start = { session.open(id, code) }
    val limit = htmlViewportLimit(LocalConfiguration.current.screenHeightDp.dp)
    val density = LocalDensity.current
    val view = LocalView.current
    val extras = DockletThemeExtras.colors
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("html_card"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, extras.hairline),
    ) {
        Column {
            BoxWithConstraints(
                Modifier.fillMaxWidth().heightIn(max = limit).clipToBounds()
                    .animateContentSize(animationSpec = tween(180))
                    .onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }
                    .then(if (ready && page == null) Modifier.clickable(
                        onClickLabel = tr(R.string.chat_html_interact), onClick = start,
                    ) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                // 截图与列表回收都沿用同一测量上限，不让当前高度反过来限制下一次排版。
                val maxPx = constraints.maxHeight.coerceAtLeast(1)
                val minPx = with(density) { HtmlMinimumHeight.roundToPx() }.coerceAtMost(maxPx)
                var measured by rememberSaveable(if (ready) code else null, constraints.maxWidth, maxPx) {
                    mutableIntStateOf(0)
                }
                val readingHistory = LocalReadingHistory.current
                val reserved = if (measured > 0) with(density) { measured.coerceIn(minPx, maxPx).toDp() }
                    else minOf(HtmlPlaceholderHeight, limit)
                if (!ready && (!streaming || block.closed)) {
                    Text(
                        tr(R.string.chat_html_unfinished),
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (page != null && visible && !dialog) {
                    LiveHtmlPage(page, Modifier.fillMaxWidth()
                        .heightIn(min = if (page.loaded) HtmlMinimumHeight else reserved)
                        .onSizeChanged { if (page.loaded) measured = it.height })
                } else {
                    val viewport = this
                    Box(Modifier.fillMaxWidth().height(reserved), contentAlignment = Alignment.Center) {
                        if (!ready) Text(tr(R.string.chat_html_incomplete))
                        else viewport.DocumentSnapshot(code, false, visible && !dialog, tr(R.string.chat_html_hint)) {
                            // 历史里的被动截图只填充预留区域。主动交互仍按网页实际高度布局。
                            if (!readingHistory) measured = it.coerceIn(minPx, maxPx)
                        }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HtmlToolbarHeight)
                    .drawBehind {
                        val stroke = 0.5.dp.toPx()
                        drawLine(extras.hairline, Offset(0f, stroke / 2f), Offset(size.width, stroke / 2f), stroke)
                    }
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val iconTint = MaterialTheme.colorScheme.onSurfaceVariant
                TextButton(
                    onClick = {
                        DockletHaptics.tick(view)
                        if (page == null) start() else session.close()
                    },
                    enabled = ready, modifier = Modifier.testTag("html_interact"),
                ) {
                    Text(tr(if (page == null) R.string.chat_html_interact else R.string.chat_html_stop), maxLines = 1)
                }
                Spacer(Modifier.weight(1f))
                IconButton({
                    DockletHaptics.tick(view)
                    source = true
                    dialog = true
                }, enabled = ready) {
                    Icon(Icons.Rounded.Code, tr(R.string.docklet_source), tint = iconTint)
                }
                IconButton({
                    DockletHaptics.tick(view)
                    copy()
                    copied = true
                }, enabled = code.isNotBlank()) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else ActionIcons.Copy,
                        contentDescription = tr(R.string.docklet_copy_source),
                        tint = if (copied) MaterialTheme.colorScheme.primary else iconTint,
                        modifier = Modifier.size(19.dp),
                    )
                }
                IconButton({
                    DockletHaptics.tick(view)
                    start()
                    source = false
                    dialog = true
                }, enabled = ready) {
                    Icon(Icons.Rounded.Fullscreen, tr(R.string.docklet_full_screen_preview), tint = iconTint)
                }
            }
        }
    }
    if (dialog) {
        HtmlPreviewDialog(
            lang = "html-preview", code = code, onCopy = copy, onDismiss = { dialog = false },
            initialSource = source, downloadAction = { SaveHtml(code) },
            liveContent = {
                if (page != null) LiveHtmlPage(page)
                else LaunchedEffect(id, code) { start() }
            },
        )
    }
}

@Composable
private fun LiveHtmlPage(page: HtmlPage, inlineModifier: Modifier? = null) {
    val context = LocalContext.current
    val dark = DockletThemeExtras.colors.isDark
    var failed by remember(page) { mutableStateOf(false) }
    LaunchedEffect(page) {
        if (page.view != null) return@LaunchedEffect
        val document = withContext(Dispatchers.Default) {
            offlineDocument(buildSandboxedHtmlDocument(page.code, isSvg = false, isDark = dark))
        }
        withContext(Dispatchers.Main.immediate) {
            if (page.closed || page.view != null) return@withContext
            try {
                page.view = offlineWebView(context, true, dark) { page.loaded = true }.apply {
                    loadDataWithBaseURL("about:blank", document, "text/html", "UTF-8", null)
                }
            } catch (_: RuntimeException) {
                failed = true
            }
        }
    }
    val view = page.view
    if (view == null) {
        Box(inlineModifier ?: Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(tr(if (failed) R.string.chat_html_unavailable else R.string.docklet_preparing_preview))
        }
        return
    }
    // 内嵌与全屏各有自己的容器。旧容器延迟释放时不得移除已经转移到新容器的页面。
    key(view) {
        LifecycleResumeEffect(view) {
            view.onResume()
            onPauseOrDispose { if (!page.closed) view.onPause() }
        }
        AndroidView(
            modifier = (inlineModifier ?: Modifier.fillMaxSize()).testTag("html_live"),
            factory = { ctx ->
                FrameLayout(ctx).apply {
                    (view.parent as? ViewGroup)?.removeView(view)
                    addView(view, ViewGroup.LayoutParams.MATCH_PARENT,
                        if (inlineModifier != null) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT)
                }
            },
            onRelease = { it.removeAllViews() },
            update = {},
        )
    }
}

@Composable
private fun SaveHtml(code: String) {
    val context = LocalContext.current
    val notify = rememberSessionNotice()
    val scope = rememberCoroutineScope()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    checkNotNull(context.contentResolver.openOutputStream(uri)).bufferedWriter().use { it.write(code) }
                }.isSuccess
            }
            notify(tr(if (success) R.string.docklet_saved else R.string.docklet_could_not_save_check_the_file))
        }
    }
    IconButton({
        runCatching { save.launch("preview.html") }
            .onFailure { notify(tr(R.string.docklet_could_not_select_a_save_location)) }
    }) {
        Icon(Icons.Rounded.Download, tr(R.string.docklet_save_as))
    }
}
