package dev.ddgrcf.docklet.ui

import android.content.ClipData
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.data.WebPreview
import dev.ddgrcf.docklet.data.WebPreviewTarget
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private enum class PreviewStop { DISCONNECTED, FAILED }

@Composable
internal fun WebPreviewDialog(
    station: String,
    target: WebPreviewTarget,
    open: suspend () -> WebPreview,
    dismiss: () -> Unit,
) {
    DisposableEffect(Unit) {
        fullPreviewCount.intValue++
        onDispose { fullPreviewCount.intValue-- }
    }
    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        SessionNoticeLayer {
            var attempt by remember { mutableIntStateOf(0) }
            key(target, attempt) {
                PreviewAttempt(station, target, open, dismiss, retry = { attempt++ })
            }
        }
    }
}

@Composable
private fun PreviewAttempt(
    station: String,
    target: WebPreviewTarget,
    open: suspend () -> WebPreview,
    dismiss: () -> Unit,
    retry: () -> Unit,
) {
    var active by remember { mutableStateOf<WebPreview?>(null) }
    var stopped by remember { mutableStateOf<PreviewStop?>(null) }
    var details by remember { mutableStateOf(false) }
    var browser by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }

    // 每次尝试只持有一条连接。断开、页面加载失败、重试或离开会话都会取消协程并关闭隧道。
    if (stopped == null) {
        LaunchedEffect(Unit) {
            try {
                open().use { preview ->
                    active = preview
                    preview.failed.first { it }
                }
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
            }
            stopped = PreviewStop.FAILED
        }
    }

    val preview = active
    val failure = stopped
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxSize().testTag("web_preview_dialog"), color = colors.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            PreviewHeader(station, target, connected = preview != null && failure == null,
                stopped = failure != null, dismiss = dismiss, details = { details = true },
                refresh = {
                    if (failure != null) retry() else {
                        loading = true
                        browser?.reload()
                    }
                })
            HairlineDivider()
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                when {
                    failure != null -> PreviewStopped(failure, station, target.port, retry)
                    preview == null -> CircularProgressIndicator(Modifier.size(28.dp))
                    else -> {
                        AndroidView<View>(
                            modifier = Modifier.fillMaxSize().testTag("web_preview_page"),
                            factory = { context ->
                                try {
                                    WebView(context).also { view ->
                                        browser = view
                                        view.loadWebPreview(preview, loaded = { loading = false },
                                            failed = { stopped = PreviewStop.FAILED })
                                    }
                                } catch (_: RuntimeException) {
                                    browser?.destroy()
                                    browser = null
                                    stopped = PreviewStop.FAILED
                                    View(context)
                                }
                            },
                            onRelease = { view ->
                                browser = null
                                if (view is WebView) {
                                    view.destroy()
                                    // 只清理这个预览的授权与存储，不影响其他窗口。
                                    CookieManager.getInstance().setCookie(preview.url, preview.expiredCookie, null)
                                    val origin = "http://" + java.net.URI(preview.url).rawAuthority
                                    WebStorage.getInstance().deleteOrigin(origin)
                                }
                            },
                        )
                        if (loading) {
                            LinearProgressIndicator(Modifier.align(Alignment.TopCenter).fillMaxWidth())
                            LaunchedEffect(Unit) {
                                delay(30_000)
                                stopped = PreviewStop.FAILED
                            }
                        }
                    }
                }
            }
        }
    }
    if (details && preview != null && failure == null) {
        PreviewDetails(station, target, preview.latencyMs, dismiss = { details = false },
            disconnect = { stopped = PreviewStop.DISCONNECTED })
    }
}

@Composable
private fun PreviewHeader(
    station: String,
    target: WebPreviewTarget,
    connected: Boolean,
    stopped: Boolean,
    dismiss: () -> Unit,
    details: () -> Unit,
    refresh: () -> Unit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    if (copied) LaunchedEffect(Unit) { delay(1500); copied = false }
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IconButton(onClick = dismiss) {
            Icon(Icons.Rounded.Close, tr(R.string.docklet_close_preview), tint = colors.onSurfaceVariant)
        }
        CompactRippleTarget(
            onClick = details,
            enabled = connected,
            role = null,
            onClickLabel = tr(R.string.web_preview_details),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            contentAlignment = Alignment.CenterStart,
            rippleShape = RoundedCornerShape(8.dp),
            ripplePadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
        ) {
            Column(verticalArrangement = Arrangement.Center) {
                Text(target.displayAddress, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (connected) Box(Modifier.size(7.dp).background(DockletThemeExtras.colors.runningDot, CircleShape))
                    val status = when {
                        connected -> station
                        stopped -> tr(R.string.web_preview_offline, station)
                        else -> tr(R.string.web_preview_connecting, station)
                    }
                    Text(status, Modifier.weight(1f, fill = false), color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (connected) Icon(Icons.Rounded.ExpandMore, null, Modifier.size(15.dp), colors.onSurfaceVariant)
                }
            }
        }
        IconButton(onClick = {
            scope.launch {
                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(target.displayAddress, target.url)))
                copied = true
            }
        }) {
            Icon(if (copied) Icons.Rounded.Check else ActionIcons.Copy, tr(R.string.web_preview_copy),
                Modifier.size(19.dp), if (copied) colors.primary else colors.onSurfaceVariant)
        }
        IconButton(onClick = refresh, enabled = connected || stopped) {
            Icon(ActionIcons.Refresh, tr(if (stopped) R.string.docklet_reconnect else R.string.docklet_refresh_preview),
                Modifier.size(20.dp))
        }
    }
}

@Composable
private fun PreviewStopped(reason: PreviewStop, station: String, port: Int, retry: () -> Unit) {
    val failed = reason == PreviewStop.FAILED
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Rounded.LinkOff, null, Modifier.size(36.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Text(tr(if (failed) R.string.web_preview_failed else R.string.web_preview_disconnected),
            style = MaterialTheme.typography.titleLarge)
        Text(if (failed) tr(R.string.web_preview_check, station, port) else tr(R.string.web_preview_resume, station),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center)
        Button(onClick = retry) { Text(tr(if (failed) R.string.docklet_retry else R.string.docklet_reconnect)) }
    }
}

@Composable
private fun PreviewDetails(
    station: String,
    target: WebPreviewTarget,
    latencyMs: Long,
    dismiss: () -> Unit,
    disconnect: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val extras = DockletThemeExtras.colors
    DockletSheet(onDismissRequest = dismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr(R.string.web_preview_details), style = MaterialTheme.typography.titleLarge)
                Text(tr(R.string.docklet_connected), Modifier.weight(1f), color = extras.runningDot,
                    style = MaterialTheme.typography.labelMedium)
                IconButton(onClick = dismiss) { Icon(Icons.Rounded.Close, tr(R.string.docklet_close)) }
            }
            Surface(shape = RoundedCornerShape(18.dp), color = colors.background, border = BorderStroke(.5.dp, extras.hairline)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    PreviewEndpoint(Icons.Rounded.Smartphone, tr(R.string.docklet_device_kind_phone))
                    Column(Modifier.weight(1.4f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            HairlineDivider(Modifier.weight(1f))
                            Icon(Icons.Rounded.Lock, null, Modifier.padding(horizontal = 6.dp).size(16.dp), extras.runningDot)
                            HairlineDivider(Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(tr(R.string.web_preview_relay), style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                    PreviewEndpoint(Icons.Rounded.Computer, station)
                }
            }
            PreviewInfo(Icons.Rounded.Language, tr(R.string.web_preview_address), target.displayAddress)
            PreviewInfo(Icons.Rounded.Schedule, tr(R.string.web_preview_latency), tr(R.string.web_preview_ms, latencyMs))
            HairlineDivider()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Shield, null, Modifier.size(18.dp), extras.runningDot)
                Text(tr(R.string.web_preview_scope), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            OutlinedButton(onClick = disconnect, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error)) {
                Icon(Icons.Rounded.LinkOff, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr(R.string.web_preview_disconnect), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun RowScope.PreviewEndpoint(icon: ImageVector, label: String) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PreviewInfo(icon: ImageVector, label: String, value: String) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, Modifier.size(18.dp), tint = muted)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = muted)
        Text(value, Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.labelLarge,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
