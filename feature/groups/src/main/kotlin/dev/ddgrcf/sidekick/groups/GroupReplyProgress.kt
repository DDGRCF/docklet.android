package dev.ddgrcf.sidekick.groups

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.proto.v1.AgentGroup

private val MemberWidth = 36.dp
private val StackedStep = 14.dp
private val FaceSize = 24.dp
private val SpinnerSize = 12.dp

/** 多人时先点开头像堆，再选成员；只有一人时直接进入。 */
@Composable
internal fun GroupReplyProgress(
    room: AgentGroup,
    members: List<String>,
    avatars: GroupAvatars,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    jump: (String) -> Unit,
    modifier: Modifier,
) {
    if (members.isEmpty()) return
    val single = members.size == 1
    val open = !single && expanded
    val step by animateDpAsState(
        if (open) MemberWidth else StackedStep, tween(260), label = "groupReplyStep",
    )
    // 移动中的头像不接收跳转，避免连续点按时误进相邻成员的会话。
    val selectable = single || (open && step == MemberWidth)
    val enter = tr(R.string.group_member_enter)
    val colors = MaterialTheme.colorScheme
    val tint = colors.onSurfaceVariant
    val description = tr(R.string.group_progress_members, members.joinToString(", ") { room.memberName(avatars, it) })
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // 按展开后的实际像素宽度预留进度圈，避免动画中途替换末位头像。
        val slotPx = with(LocalDensity.current) { MemberWidth.roundToPx() }
        val capacity = (constraints.maxWidth / slotPx - 1).coerceAtLeast(1)
        val visible = if (members.size <= capacity) members.size else capacity - 1
        val target = Modifier.size(MemberWidth, 48.dp).clip(CircleShape)
        val rowAction = when {
            !single && !open -> Modifier.clickable(
                interactionSource = null, indication = null, role = Role.Button,
                onClickLabel = tr(R.string.group_progress_expand),
            ) { onExpandedChange(true) }
            open -> Modifier.pointerInput(Unit) { detectTapGestures {} }
            else -> Modifier
        }
        Row(Modifier.testTag("group_reply_row").then(rowAction), verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(step - MemberWidth)) {
                for (tool in members.take(visible)) key(tool) {
                    val action = if (selectable) {
                        val name = room.memberName(avatars, tool)
                        Modifier.semantics { contentDescription = name }
                            .clickable(role = Role.Button, onClickLabel = enter) { jump(tool) }
                    } else Modifier
                    Box(target.testTag("group_reply_member_$tool").then(action), contentAlignment = Alignment.Center) {
                        // 细线固定在每个头像的外沿，叠放时用页面底色隔开相邻头像。
                        Box(
                            Modifier.size(FaceSize).testTag("group_reply_face_$tool")
                                .border(.5.dp, colors.outlineVariant, CircleShape)
                                .clip(CircleShape).background(colors.background).clearAndSetSemantics {},
                            contentAlignment = Alignment.Center,
                        ) {
                            avatars.Portrait(room, tool, FaceSize, slot = GroupPortraitSlot.PROGRESS, state = "working")
                        }
                    }
                }
            }
            if (visible < members.size) {
                var menu by remember(room.id, room.run_id, open) { mutableStateOf(false) }
                val action = if (selectable) Modifier.clickable(
                    role = Role.Button, onClickLabel = tr(R.string.group_progress_all),
                ) { menu = true } else Modifier
                Box(contentAlignment = Alignment.Center) {
                    Box(target.then(action), contentAlignment = Alignment.Center) {
                        Text("+${members.size - visible}", style = MaterialTheme.typography.labelMedium,
                            color = tint, maxLines = 1)
                    }
                    DropdownMenu(
                        expanded = menu,
                        onDismissRequest = { menu = false },
                        shape = RoundedCornerShape(16.dp),
                        containerColor = colors.surfaceContainer,
                        border = BorderStroke(0.5.dp, colors.outlineVariant),
                    ) {
                        for (tool in members) key(tool) {
                            DropdownMenuItem(
                                text = { Text(room.memberName(avatars, tool), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { avatars.Portrait(room, tool, 28.dp) },
                                onClick = { menu = false; jump(tool) },
                            )
                        }
                    }
                }
            }
            val collapse = if (open) Modifier.clickable(
                role = Role.Button, onClickLabel = tr(R.string.group_progress_collapse),
            ) { onExpandedChange(false) } else Modifier
            Box(target.then(collapse).padding(start = 4.dp), contentAlignment = Alignment.CenterStart) {
                CircularProgressIndicator(
                    Modifier.size(SpinnerSize).testTag("group_reply_progress").semantics { contentDescription = description },
                    strokeWidth = 1.5.dp, color = tint, trackColor = tint.copy(alpha = .2f),
                )
            }
        }
    }
}
