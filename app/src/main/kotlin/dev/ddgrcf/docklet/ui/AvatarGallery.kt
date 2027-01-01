package dev.ddgrcf.docklet.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.motion.PixelStack
import dev.ddgrcf.docklet.motion.RoomModels
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras

private fun avatarCharacterLabel(id: String): String = when (id) {
    "cube_bot" -> tr(R.string.agent_avatar_cube_bot)
    "cube_tv" -> tr(R.string.agent_avatar_cube_tv)
    "cube_knight" -> tr(R.string.agent_avatar_cube_knight)
    "cube_astro" -> tr(R.string.agent_avatar_cube_astro)
    "cube_arcade" -> tr(R.string.agent_avatar_cube_arcade)
    "cube_cat" -> tr(R.string.agent_avatar_cube_cat)
    "cube_dino" -> tr(R.string.agent_avatar_cube_dino)
    "cube_owl" -> tr(R.string.agent_avatar_cube_owl)
    "cube_core" -> tr(R.string.agent_avatar_cube_core)
    "head_bot" -> tr(R.string.agent_avatar_head_bot)
    "head_kitty" -> tr(R.string.agent_avatar_head_kitty)
    "head_tv" -> tr(R.string.agent_avatar_head_tv)
    "head_shiba" -> tr(R.string.agent_avatar_head_shiba)
    "head_frog" -> tr(R.string.agent_avatar_head_frog)
    "head_panda" -> tr(R.string.agent_avatar_head_panda)
    "head_dev" -> tr(R.string.agent_avatar_head_dev)
    "head_slime" -> tr(R.string.agent_avatar_head_slime)
    "head_king" -> tr(R.string.agent_avatar_head_king)
    "pod_arc" -> tr(R.string.agent_avatar_pod_arc)
    "pod_plume" -> tr(R.string.agent_avatar_pod_plume)
    "pod_tide" -> tr(R.string.agent_avatar_pod_tide)
    "pod_orbit" -> tr(R.string.agent_avatar_pod_orbit)
    "pod_folio" -> tr(R.string.agent_avatar_pod_folio)
    "pod_buoy" -> tr(R.string.agent_avatar_pod_buoy)
    "pod_compass" -> tr(R.string.agent_avatar_pod_compass)
    "pod_loop" -> tr(R.string.agent_avatar_pod_loop)
    "pod_bud" -> tr(R.string.agent_avatar_pod_bud)
    else -> id
}

private class AvatarSection(
    val title: Int,
    private val all: List<Int>,
    private val compact: (Int) -> List<Int>,
) {
    fun visible(selected: Int, expanded: Boolean): List<Int> =
        if (expanded) all else compact(selected)
}

private fun featuredSection(title: Int, catalog: List<Int>, featured: List<Int>) =
    AvatarSection(title, featured + (catalog - featured.toSet())) { selected ->
        if (selected in catalog && selected !in featured) featured.dropLast(1) + selected else featured
    }

private val groups = listOf(
    featuredSection(R.string.agent_avatar_group_blocks, RoomModels.blocks, listOf(18, 20, 25)),
    featuredSection(R.string.agent_avatar_group_heads, RoomModels.heads, listOf(28, 30, 32)),
    featuredSection(
        R.string.agent_avatar_group_pods,
        listOf(54, 57, 58, 59, 60, 61, 55, 56, 62),
        listOf(54, 57, 58),
    ),
)

internal fun avatarGroup(slot: Int) = RoomModels.section(slot)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AvatarGallery(
    identity: AgentIdentity, group: Int, available: Dp, changeGroup: (Int) -> Unit, choose: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // 三栏放得下时由同一行分配余数，避免每栏单独取整让末项多出一个可滚动像素。
        val labels = groups.map { tr(it.title) }
        val regular = MaterialTheme.typography.bodyMedium
        val selected = MaterialTheme.typography.titleSmall
        val measure = rememberTextMeasurer()
        val widest = labels.maxOf { label ->
            maxOf(measure.measure(label, regular).size.width, measure.measure(label, selected).size.width)
        }
        val tabs: @Composable () -> Unit = {
            labels.forEachIndexed { index, label ->
                val active = group == index
                Tab(
                    selected = active, onClick = { changeGroup(index) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    selectedContentColor = colors.primary, unselectedContentColor = colors.onSurfaceVariant,
                ) {
                    Text(label, Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
                        maxLines = 1,
                        style = if (active) selected else regular)
                }
            }
        }
        val minimum = maxOf(48.dp, with(LocalDensity.current) { widest.toDp() } + 16.dp)
        if (maxWidth >= minimum * groups.size) {
            PrimaryTabRow(group, containerColor = Color.Transparent, divider = {}, tabs = tabs)
        } else {
            PrimaryScrollableTabRow(
                selectedTabIndex = group, edgePadding = 0.dp, minTabWidth = minimum,
                containerColor = Color.Transparent, divider = {}, tabs = tabs,
            )
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        val columns = 3
        val space = 10.dp
        val width = minOf(112.dp, (maxWidth - space * (columns - 1)) / columns)
        // 为分类、上下间距和收起按钮各自留出空间。展开时保持图块尺寸。
        val fixed = 48.dp + 16.dp + space * 2 + 48.dp + 12.dp
        val tile = minOf(width, ((available - fixed) / 3).coerceAtLeast(72.dp))
        Column(Modifier.align(Alignment.TopCenter).selectableGroup(), verticalArrangement = Arrangement.spacedBy(space)) {
            for (row in groups[group].visible(identity.portrait, expanded).chunked(columns)) {
                Row(horizontalArrangement = Arrangement.spacedBy(space)) {
                    for (slot in row) {
                        val actor = PixelStack.character(slot)
                        val label = avatarCharacterLabel(actor.id)
                        val selected = slot == identity.portrait
                        val base = lerp(colors.surface, Color(actor.bgArgb), if (DockletThemeExtras.colors.isDark) 0.09f else 0.62f)
                        val shape = RoundedCornerShape(16.dp)
                        Box(
                            Modifier.width(width).heightIn(min = tile).clip(shape).background(if (selected) colors.primaryContainer else base)
                                .then(if (selected) Modifier.border(2.dp, colors.primary, shape) else Modifier)
                                .selectable(selected, role = Role.RadioButton) { choose(slot) }
                                .semantics { contentDescription = label },
                            contentAlignment = Alignment.Center,
                        ) {
                            AgentAvatar(identity.copy(portrait = slot), tile * 0.9f, thumbnail = true)
                            if (selected) Icon(Icons.Rounded.Check, null,
                                Modifier.align(Alignment.BottomEnd).padding(4.dp).size(16.dp)
                                    .background(colors.primary, CircleShape).padding(2.dp),
                                tint = colors.onPrimary)
                        }
                    }
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        TextButton(onClick = { expanded = !expanded }) {
            Text(tr(if (expanded) R.string.avatar_fewer else R.string.avatar_more))
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
        }
    }
}
