package dev.ddgrcf.docklet.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.data.WebPreviewTarget
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras

internal class WebPreviewLauncher(val station: String, val open: (WebPreviewTarget) -> Unit)

// GFM 不一定识别没有域名后缀的裸地址。只补普通文字，保留代码及已有链接的语义。
private val bareHttp = Regex("""(?<![a-z0-9_./?=&%-])http://[^\s<>"'，。；！？、（）【】《》]+""", RegexOption.IGNORE_CASE)

internal fun linkWebPreviews(spans: List<MdSpan>): List<MdSpan> {
    if (spans.none { it.linkUrl == null && !it.code && it.text.contains("http://", ignoreCase = true) }) return spans
    return buildList {
        for (span in spans) {
            if (span.linkUrl != null || span.code) {
                add(span)
                continue
            }
            var offset = 0
            for (match in bareHttp.findAll(span.text)) {
                val url = match.value.trimEnd('.', ',', ';', '!', ')', ']')
                if (WebPreviewTarget.parse(url) == null) continue
                if (match.range.first > offset) add(span.copy(text = span.text.substring(offset, match.range.first)))
                add(span.copy(text = url, linkUrl = url))
                offset = match.range.first + url.length
            }
            if (offset < span.text.length) add(span.copy(text = span.text.substring(offset)))
        }
    }
}

// 原始地址仅供显式复制。标题省略查询参数和片段，不使用手机端的代理地址。
internal val WebPreviewTarget.displayAddress: String
    get() = url.substringAfter("://").substringBefore('?').substringBefore('#').removeSuffix("/")

@Composable
internal fun WebPreviewCard(preview: WebPreviewLauncher, target: WebPreviewTarget) {
    val colors = MaterialTheme.colorScheme
    DisableSelection {
        Surface(
            onClick = { preview.open(target) },
            modifier = Modifier.fillMaxWidth().testTag("web_preview_card"),
            shape = RoundedCornerShape(14.dp),
            color = colors.surface,
            border = BorderStroke(0.5.dp, DockletThemeExtras.colors.hairline),
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(38.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Language, null, Modifier.size(21.dp), tint = colors.primary)
                }
                Column(Modifier.weight(1f)) {
                    Text(target.displayAddress, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(tr(R.string.web_preview_via, preview.station), style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Rounded.ChevronRight, null, Modifier.size(19.dp), tint = colors.onSurfaceVariant)
            }
        }
    }
}
