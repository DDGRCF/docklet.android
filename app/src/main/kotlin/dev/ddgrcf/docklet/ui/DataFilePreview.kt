package dev.ddgrcf.docklet.ui

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.vm.MAX_DOWNLOAD_BYTES
import java.io.File
import kotlinx.coroutines.*

/** 外部 ContentProvider 不一定支持随机访问。只在当前预览期间保留受限的本地副本。 */
private suspend fun AttachmentSource.withLocalFile(context: Context, ready: suspend (File) -> Unit) {
    localFile?.let { return ready(it) }
    val file = File.createTempFile("preview-", ".data", context.cacheDir)
    try {
        checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            file.outputStream().use { output ->
                val bytes = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(bytes)
                    if (count < 0) break
                    total += count
                    check(total <= MAX_DOWNLOAD_BYTES)
                    output.write(bytes, 0, count)
                }
            }
        }
        ready(file)
    } finally {
        file.delete()
    }
}

@Composable
internal fun DataFilePreview(source: AttachmentSource, dismiss: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    var archive by remember { mutableStateOf<ArchiveIndex?>(null) }
    var database by remember { mutableStateOf<DatabasePage?>(null) }
    var selected by remember { mutableStateOf<String?>(null) }
    var page by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(source) {
        try {
            withContext(Dispatchers.IO) {
                source.withLocalFile(context) { file ->
                    if (source.kind == PreviewKind.ZIP) archive = archiveIndex(file)
                    else snapshotFlow { selected to page }.collect { (table, number) ->
                        database = null
                        database = databasePage(file, table, number)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    if (failed) {
        FileHandoff(source, dismiss)
        return
    }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        SessionNoticeLayer {
            val colors = MaterialTheme.colorScheme
            Surface(Modifier.fillMaxSize(), color = colors.background) {
                Column(Modifier.systemBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton({
                            DockletHaptics.tick(view)
                            dismiss()
                        }) {
                            Icon(
                                Icons.Rounded.Close,
                                tr(R.string.docklet_close_preview),
                                tint = colors.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = source.name,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        AttachmentMenu(source)
                    }
                    HairlineDivider()
                    val zip = archive
                    val db = database
                    when {
                        zip != null -> ArchiveEntries(zip, Modifier.weight(1f).fillMaxWidth())
                        db != null && db.tables.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            EmptyStateView(
                                icon = DocumentIcon,
                                title = source.name,
                                subtitle = tr(R.string.docklet_preview_no_tables),
                            )
                        }
                        db != null -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                db.tables.forEach { table ->
                                    FilterChip(
                                        selected = table == (selected ?: db.tables.first()),
                                        onClick = {
                                            DockletHaptics.tick(view)
                                            selected = table
                                            page = 0
                                        },
                                        label = { Text(table, fontFamily = FontFamily.Monospace) },
                                    )
                                }
                            }
                            HairlineDivider()
                            Box(Modifier.weight(1f).fillMaxWidth()) { key(selected, page) { PreviewTable(db.rows) } }
                            HairlineDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(
                                    onClick = {
                                        DockletHaptics.tick(view)
                                        page--
                                    },
                                    enabled = page > 0,
                                ) { Text(tr(R.string.docklet_previous_page)) }
                                Text(
                                    text = tr(R.string.docklet_page, (page + 1).toString()),
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                                    color = colors.onSurfaceVariant,
                                )
                                TextButton(
                                    onClick = {
                                        DockletHaptics.tick(view)
                                        page++
                                    },
                                    enabled = db.more,
                                ) { Text(tr(R.string.docklet_next_page)) }
                            }
                        }
                        else -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArchiveEntries(index: ArchiveIndex, modifier: Modifier = Modifier) {
    if (index.items.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            EmptyStateView(
                icon = DocumentIcon,
                title = tr(R.string.docklet_this_directory_is_empty),
                subtitle = "",
            )
        }
        return
    }
    LazyColumn(modifier) {
        items(index.items.size) { i ->
            val entry = index.items[i]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = DocumentIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = entry.path,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (entry.size >= 0) {
                    Text(
                        text = humanSize(entry.size),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (i < index.items.lastIndex) {
                HairlineDivider(Modifier.padding(start = 46.dp))
            }
        }
        if (index.truncated) item {
            HairlineDivider()
            Text(
                text = tr(R.string.docklet_preview_zip_limit),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}
