package dev.ddgrcf.docklet.groups

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.proto.v1.AgentGroup
import dev.ddgrcf.docklet.proto.v1.AgentGroupSession
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** 由宿主提供普通会话的尺寸和分隔线，群聊模块只决定每行展示什么。 */
data class GroupLayout(
    val headerHeight: Dp,
    val inset: Dp,
    val avatarSlot: Dp,
    val gap: Dp,
    val hairline: Color,
) {
    val textStart get() = inset + avatarSlot + gap
}

@Composable
internal fun GroupRow(
    room: AgentGroup, avatars: GroupAvatars, sessions: List<AgentGroupSession>, layout: GroupLayout, open: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val post = room.posts.lastOrNull()
    val active = room.activeMembers()
    val attention = room.profiles.asSequence().filter { it.tool in active }
        .mapNotNull { it.sessionIn(sessions) }.firstOrNull { it.state == "approval" || it.state == "input" }
    val state = when {
        attention != null -> room.memberName(avatars, attention.tool) + " · " + sessionState(attention.state)
        room.stage == "updating" -> tr(R.string.group_updating)
        active.isNotEmpty() -> active.joinToString("、") { room.memberName(avatars, it) } +
            " · " + tr(if (room.stage == "review") R.string.group_member_review else R.string.group_member_running)
        room.stage == "interrupted" || room.stage == "stopped" -> groupLabel(room.stage)
        post == null -> room.members.joinToString(" · ") { room.memberName(avatars, it) }
        else -> null
    }
    val view = LocalView.current
    Surface(onClick = {
        GroupHaptics.click(view)
        open()
    }, color = colors.background) {
        Row(Modifier.fillMaxWidth().padding(horizontal = layout.inset, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(layout.gap)) {
            GroupCover(room, avatars, active, sessions, layout.avatarSlot)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(room.name, Modifier.weight(1f), style = typography.titleSmall, fontSize = 15.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (room.updated_unix_ms > 0) {
                        val date = Instant.ofEpochMilli(room.updated_unix_ms).atZone(ZoneId.systemDefault())
                        val format = if (date.toLocalDate() == LocalDate.now()) DateTimeFormatter.ofPattern("HH:mm")
                            else DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
                        Text(format.format(date), style = typography.labelSmall.copy(fontFeatureSettings = "tnum"), maxLines = 1, color = colors.onSurfaceVariant)
                    }
                }
                if (post != null) {
                    val who = when (post.author) {
                        "schedule" -> tr(R.string.team_plan)
                        "system" -> tr(R.string.team_reminder)
                        "human" -> tr(R.string.group_you)
                        else -> room.memberName(avatars, post.author)
                    }
                    val content = when {
                        post.kind == "error" -> memberError(post.text)
                        post.text.isBlank() -> tr(R.string.group_file_preview)
                        else -> post.text.trim().replace('\n', ' ')
                    }
                    Text(tr(R.string.group_message_preview, who, content), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = typography.bodySmall, color = colors.onSurfaceVariant)
                }
                if (state != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (active.isNotEmpty()) Surface(Modifier.size(7.dp), shape = CircleShape,
                        color = if (attention != null) colors.tertiary else colors.primary) {}
                    Text(state, maxLines = 1, overflow = TextOverflow.Ellipsis, style = typography.labelMedium,
                        color = when {
                            attention != null -> colors.tertiary
                            active.isNotEmpty() -> colors.primary
                            else -> colors.onSurfaceVariant.copy(alpha = .82f)
                        })
                }
            }
        }
    }
}

@Composable
private fun GroupCover(
    room: AgentGroup, avatars: GroupAvatars, active: Set<String>, sessions: List<AgentGroupSession>, size: Dp,
) {
    val colors = MaterialTheme.colorScheme
    val pair = room.members.size == 2
    Surface(Modifier.size(size), shape = RoundedCornerShape(28), color = colors.onSurfaceVariant.copy(alpha = .09f)) {
        Box(Modifier.fillMaxSize().padding(1.dp)) {
            room.members.take(3).forEachIndexed { i, tool ->
                val anchor = when {
                    pair -> if (i == 0) Alignment.TopStart else Alignment.BottomEnd
                    i == 0 -> Alignment.TopCenter
                    i == 1 -> Alignment.BottomStart
                    else -> Alignment.BottomEnd
                }
                val state = if (tool !in active) "idle" else room.profiles.firstOrNull { it.tool == tool }
                    ?.sessionIn(sessions)?.state?.takeIf { it == "input" || it == "approval" } ?: "working"
                Box(Modifier.align(anchor)) {
                    avatars.Portrait(room, tool, size * (if (pair) .6f else .48f), slot = GroupPortraitSlot.COVER, state = state)
                }
            }
        }
    }
}
