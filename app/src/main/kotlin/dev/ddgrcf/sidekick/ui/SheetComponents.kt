package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DockletSheet(onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { SheetHandle() },
        content = content,
    )
}

@Composable
internal fun SheetHandle() {
    Box(Modifier.padding(vertical = 15.dp).size(34.dp, 4.dp)
        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .35f), RoundedCornerShape(2.dp)))
}

@Composable
internal fun SheetTabs(
    modifier: Modifier = Modifier,
    position: State<Float>? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth()
            .background(colors.primary.copy(alpha = .08f).compositeOver(colors.surface), RoundedCornerShape(14.dp))
            .padding(4.dp).selectableGroup()
            .drawBehind {
                if (position == null) return@drawBehind
                val half = size.width / 2
                val fraction = if (layoutDirection == LayoutDirection.Rtl) 1f - position.value else position.value
                drawRoundRect(colors.surface, Offset(half * fraction, 0f), Size(half, size.height),
                    CornerRadius(10.dp.toPx()))
            },
        content = content,
    )
}

@Composable
internal fun RowScope.SheetTab(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    highlight: Boolean = selected,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (selected) colors.primary else colors.onSurfaceVariant
    Row(
        modifier.weight(1f).clip(RoundedCornerShape(10.dp))
            .then(if (highlight) Modifier.background(colors.surface) else Modifier)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .heightIn(min = 40.dp).padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(16.dp), tint = tint)
            Spacer(Modifier.width(6.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, color = tint,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** 让长按菜单延续列表中的图标和标题，短屏下整个菜单均可滚动。 */
@Composable
internal fun ActionSheet(
    onDismissRequest: () -> Unit,
    title: String,
    subtitle: String,
    icon: @Composable () -> Unit,
    status: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    DockletSheet(onDismissRequest) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).background(
                    MaterialTheme.colorScheme.primary.copy(alpha = .055f), ProjectTileShape,
                ), contentAlignment = Alignment.Center) { icon() }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (subtitle.isNotBlank()) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.StartEllipsis)
                    }
                    status()
                }
            }
            HairlineDivider(Modifier.padding(bottom = 4.dp))
            content()
        }
    }
}
