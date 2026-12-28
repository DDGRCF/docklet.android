package dev.ddgrcf.docklet.groups

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import dev.ddgrcf.docklet.proto.v1.AgentGroup
import dev.ddgrcf.docklet.proto.v1.AgentGroupSession

/** 进度行的头像沿用会话动作，宿主单独限制小尺寸下的活动范围。 */
enum class GroupPortraitSlot { STILL, COVER, MESSAGE, PROGRESS }

/** 头像和伙伴状态由宿主在本机维护。群组协议只使用原始工具 ID。 */
interface GroupFaces {
    @Composable fun MemberEditor(room: AgentGroup, active: Set<String>, states: Map<String, String> = emptyMap())
    @Composable fun Portrait(
        room: AgentGroup, tool: String, size: Dp, edit: Boolean = false,
        slot: GroupPortraitSlot = GroupPortraitSlot.STILL, state: String = "idle",
    )
    @Composable fun SessionPortrait(session: AgentGroupSession, size: Dp)
    fun name(room: AgentGroup, tool: String): String
}

/** 建群和管理时的本机草稿，仅在工作站确认成员设置后提交。 */
interface GroupAvatarDraft : GroupFaces {
    fun commit(room: AgentGroup)
}

interface GroupAvatars : GroupFaces {
    @Composable fun ReplyPortrait(room: AgentGroup, tool: String, live: Boolean, state: String = "idle", editable: Boolean = true)
    @Composable fun ListeningPortraits(room: AgentGroup, topic: Long, tools: List<String>)
    fun draft(): GroupAvatarDraft
    fun typing(room: AgentGroup, tools: List<String>, delta: Int, text: String, cursor: Int)
    fun submitting(room: AgentGroup, tools: List<String>, requestId: String)
    fun sent(room: AgentGroup, tools: List<String>, text: String)
    fun forget(group: String, tools: List<String>)
}

fun AgentGroup.activeMembers(): Set<String> =
    if (run_id.isBlank()) emptySet() else speakers.filterTo(linkedSetOf()) { it in members }

/** 每人只保留一个活动位置。正在发言时，角色移到消息末尾的输入状态行。 */
internal fun AgentGroup.livePortraits(active: Set<String>) = posts.asSequence()
    .filter { it.author in members && it.author !in active }
    .associate { it.author to it.seq }
