package dev.ddgrcf.docklet.ui

import android.os.SystemClock
import dev.ddgrcf.docklet.motion.behavior.CompanionMind
import dev.ddgrcf.docklet.motion.behavior.Visit
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.motion.growth.Activity
import dev.ddgrcf.docklet.motion.growth.Growth
import dev.ddgrcf.docklet.motion.PixelStack

/** 会话列表与会话内的编辑入口共享保存和恢复默认行为。 */
@Composable
internal fun EditSessionAvatar(tool: String, dismiss: () -> Unit) {
    val store = LocalAgentIdentities.current ?: return
    val key = LocalSessionAvatarKey.current
    val live = LocalAgentAvatarController.current
    val custom = store.getOrNull(key, tool)
    AgentAvatarEditor(
        original = custom ?: defaultAgentIdentity(tool),
        hasCustom = custom != null,
        dismiss = dismiss,
        save = { updated, visit ->
            store.save(key, updated, visit)
            dismiss()
        },
        clear = {
            live?.director?.mind?.reset()
            live?.work?.prompt("")
            store.clear(key)
            dismiss()
        },
    )
}

/** 当前会话的像素头像编辑器：仅对本会话生效；点击「恢复默认」会清除并退回原工具图标。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgentAvatarEditor(
    original: AgentIdentity,
    hasCustom: Boolean,
    dismiss: () -> Unit,
    save: (AgentIdentity, Visit) -> Unit,
    clear: () -> Unit,
    groupPeers: List<Pair<String, AgentIdentity>>? = null,
) {
    var slot by rememberSaveable { mutableIntStateOf(original.portrait.takeIf { it in PixelStack.slots } ?: PixelStack.slots.first()) }
    var name by rememberSaveable { mutableStateOf(original.name) }
    var bio by rememberSaveable { mutableStateOf(original.bio) }
    // 只保存尚未确认的手动养护。编辑期间收到任务结算时，将养护叠加到最新档案。
    var care by rememberSaveable { mutableStateOf("") }
    var preview by rememberSaveable { mutableIntStateOf(-1) }
    val key = LocalAvatarBridgeId.current + "/" + LocalSessionAvatarKey.current
    val growth = remember(original.motionGrowth, key, care) {
        care.fold(original.motionGrowth ?: Growth(key.hashCode())) { g, code ->
            g.experience(Activity.entries[code.digitToInt()])
        }
    }
    var showCare by rememberSaveable { mutableStateOf(false) }
    var editProfile by rememberSaveable { mutableStateOf(false) }
    var room by remember { mutableStateOf(false) }
    val live = LocalAgentAvatarController.current
    val store = LocalAgentIdentities.current
    val session = LocalSessionAvatarKey.current
    val visit = remember(store, session) { store?.friendships?.visit(session, "") ?: Visit() }
    val draftMind = remember(live) { live?.director?.mind?.preview(SystemClock.uptimeMillis()) ?: CompanionMind() }
    val previewFx = remember(draftMind, slot) { AgentAvatarController(draftMind, preview = true) }
    val view = LocalView.current
    var group by rememberSaveable { mutableIntStateOf(avatarGroup(slot)) }
    val draft = original.copy(portrait = slot, name = name, bio = bio, growth = growth)

    val commit = {
        live?.let {
            previewFx.director.mind.applyTo(it.director.mind, SystemClock.uptimeMillis())
            it.touchWake()
        }
        save(draft.copy(name = name.trim(), bio = bio.trim()), visit)
    }
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = null,
    ) {
        if (editProfile) {
            AvatarProfile(name, bio, hasCustom, dismiss = { editProfile = false }, clear = clear) { n, text ->
                name = n
                bio = text
                editProfile = false
            }
            return@ModalBottomSheet
        }
        if (room) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                AvatarRoom(draft, visit, previewFx.director.mind, groupPeers) { room = false }
                if (groupPeers != null) {
                    Button(commit, Modifier.fillMaxWidth().padding(top = 12.dp), enabled = name.isNotBlank()) {
                        Text(tr(R.string.agent_avatar_apply))
                    }
                }
            }
            return@ModalBottomSheet
        }
        AvatarToolbar(dismiss, name.isNotBlank(), commit)
        val display = if (showCare && preview >= 0) draft.copy(growth = growth.preview(preview)) else draft
        AvatarWorkspace(header = {
            AvatarInspector(display, "idle", previewFx)
            AvatarSummary(profile = {
                Column(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                        .clickable(onClickLabel = tr(R.string.avatar_profile)) { editProfile = true }
                        .padding(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleLarge)
                        Icon(Icons.Rounded.Edit, null, Modifier.padding(start = 6.dp).size(15.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FeelingLabel(previewFx.director.mind, previewFx.wakeTick, growth.temperament)
                }
            }) {
                AvatarShortcut(
                    if (showCare) Icons.Rounded.GridView else Icons.Rounded.FavoriteBorder,
                    tr(if (showCare) R.string.avatar_looks else R.string.avatar_care),
                ) { preview = -1; showCare = !showCare }
                AvatarShortcut(Icons.Rounded.Home, tr(R.string.avatar_room)) { room = true }
            }
        }) { available ->
            if (showCare) {
                GrowthControls(growth, preview, { preview = it }) { activity, action ->
                    preview = -1
                    care += activity.ordinal.toString()
                    previewFx.director.mind.learn(activity, SystemClock.uptimeMillis())
                    previewFx.director.enqueue(listOf(AvatarReactionStep(action, 1400L)), AvatarPriority.USER)
                    previewFx.touchWake()
                    DockletHaptics.tick(view)
                }
            } else {
                AvatarGallery(draft, group, available, { group = it }) { index ->
                    if (index != slot) {
                        slot = index
                        DockletHaptics.tick(view)
                    }
                }
            }
        }
    }
}

/** 展开图鉴时保留完整预览。横屏、分屏或大字号下，空间不足则允许整页滑动。 */
@Composable
private fun ColumnScope.AvatarWorkspace(
    header: @Composable () -> Unit,
    content: @Composable (Dp) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f, fill = false)) {
        val pinned = maxHeight >= 224.dp + 288.dp * LocalDensity.current.fontScale
        val scroll = rememberScrollState()
        val page = if (pinned) Modifier else Modifier.verticalScroll(scroll)
        Column(page.fillMaxWidth().padding(horizontal = 16.dp)) {
            header()
            val controls = if (pinned) Modifier.weight(1f, fill = false) else Modifier
            BoxWithConstraints(controls.fillMaxWidth()) {
                val viewport = maxHeight
                val pane = if (pinned) Modifier.verticalScroll(scroll) else Modifier
                Column(pane.fillMaxWidth().padding(bottom = 12.dp)) { content(viewport) }
            }
        }
    }
}

/** 先量实际按钮组。窄屏、大字或长译名会让按钮另起一行，避免挤掉可编辑的名称。 */
@Composable
private fun AvatarSummary(profile: @Composable () -> Unit, actions: @Composable () -> Unit) {
    Layout(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        content = {
            profile()
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) { actions() }
        },
    ) { (details, buttons), constraints ->
        val width = constraints.maxWidth
        val gap = 8.dp.roundToPx()
        val controls = buttons.measure(constraints.copy(minWidth = 0))
        val remaining = width - controls.width - gap
        val stacked = remaining < (96.dp * fontScale).roundToPx()
        val info = details.measure(constraints.copy(minWidth = 0, maxWidth = if (stacked) width else remaining))
        val height = if (stacked) info.height + gap + controls.height else maxOf(info.height, controls.height)
        layout(width, height) {
            if (stacked) {
                info.placeRelative(0, 0)
                controls.placeRelative(0, info.height + gap)
            } else {
                info.placeRelative(0, (height - info.height) / 2)
                controls.placeRelative(remaining + gap, (height - controls.height) / 2)
            }
        }
    }
}

@Composable
private fun AvatarToolbar(close: () -> Unit, enabled: Boolean, save: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp).heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(64.dp)) {
            IconButton(close) { Icon(Icons.Rounded.Close, tr(R.string.docklet_close)) }
        }
        Text(tr(R.string.agent_avatar_edit), Modifier.weight(1f).padding(start = 18.dp, end = 8.dp),
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleMedium)
        Button(onClick = save, enabled = enabled, contentPadding = PaddingValues(horizontal = 18.dp)) {
            Text(tr(R.string.agent_avatar_apply))
        }
    }
}

@Composable
private fun AvatarShortcut(icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(onClick, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}
