package dev.ddgrcf.sidekick.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.groups.GroupAvatarDraft
import dev.ddgrcf.sidekick.groups.GroupAvatars
import dev.ddgrcf.sidekick.groups.GroupPortraitSlot
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.motion.MotionContext
import dev.ddgrcf.sidekick.motion.behavior.Visit
import dev.ddgrcf.sidekick.motion.growth.Activity
import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.proto.v1.AgentGroupSession

/** 已有会话和群内成员共享一个身份。无会话的席位只暂存用户明确选择的头像。 */
internal fun AgentGroup.avatarKey(tool: String): String {
    val source = profiles.firstOrNull { it.tool == tool && it.session_id.isNotBlank() }
    if (source != null) {
        val session = AvatarSession(tool, source.conversation_id, source.session_id)
        if (session.conversation.isNotEmpty()) return session.key
    }
    return AvatarSession.member(id, tool)
}

internal class WorkstationGroupAvatars(
    private val bridge: String,
    private val store: AgentIdentities,
    private val editingForm: Boolean = false,
) : GroupAvatars, GroupAvatarDraft {
    private data class Change(val item: AgentIdentity?, val visit: Visit? = null)

    private val changes = mutableStateMapOf<String, Change>()
    private var editing by mutableStateOf<Pair<String, String>?>(null)
    private val decisions = mutableStateMapOf<String, GroupAvatarDecision>()
    private var automaticRoom: String? = null

    override fun draft() = WorkstationGroupAvatars(bridge, store, editingForm = true)

    override fun commit(room: AgentGroup) {
        for (tool in room.members) {
            val key = room.avatarKey(tool)
            changes[key]?.let { write(key, it) }
        }
        changes.clear()
    }

    private fun write(key: String, change: Change) {
        if (change.item == null) {
            AgentAvatarHub.peek(bridge, key)?.let {
                it.director.mind.reset()
                it.work.prompt("")
            }
            store.clear(key)
        } else store.save(key, change.item, change.visit)
    }

    private fun custom(key: String, tool: String): AgentIdentity? =
        if (key in changes) changes[key]?.item else store.getOrNull(key, tool)

    private fun toolName(tool: String) = tool.replaceFirstChar { it.uppercase() }

    private fun controller(room: AgentGroup, tool: String) =
        AgentAvatarHub.controller(bridge, room.avatarKey(tool), greet = false)

    override fun name(room: AgentGroup, tool: String) =
        custom(room.avatarKey(tool), tool)?.name ?: toolName(tool)

    override fun typing(room: AgentGroup, tools: List<String>, delta: Int, text: String, cursor: Int) {
        tools.forEach { controller(room, it).onType(delta, text, cursor) }
    }

    override fun submitting(room: AgentGroup, tools: List<String>, requestId: String) {
        for ((member, runner) in decisions) runner.submitting(room, requestId, member in tools)
    }

    override fun sent(room: AgentGroup, tools: List<String>, text: String) {
        if (automaticRoom == room.id) tools.forEach { controller(room, it).onGroupSend(text) }
    }

    @Composable
    override fun ListeningPortraits(room: AgentGroup, topic: Long, tools: List<String>) {
        val listening = tools.filter { decisions[it]?.topic == topic }
        if (listening.isEmpty()) return
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (tool in listening) key(tool) {
                ReplyPortrait(room, tool, live = true)
            }
        }
    }

    override fun forget(group: String, tools: List<String>) {
        // 离群和删群只回收还未关联的占位记录，永不清除原会话。
        tools.forEach {
            val key = AvatarSession.member(group, it)
            store.clear(key)
            AgentAvatarHub.forget(bridge, key)
        }
    }

    @Composable
    override fun Portrait(room: AgentGroup, tool: String, size: Dp, edit: Boolean, slot: GroupPortraitSlot, state: String) {
        val key = room.avatarKey(tool)
        val modifier = if (edit) Modifier.testTag("group_profile_$tool")
            .clickable(onClickLabel = tr(R.string.agent_avatar_edit)) { editing = tool to key }
        else Modifier
        Face(key, tool, size, slot, state, modifier)
    }

    @Composable
    override fun ReplyPortrait(room: AgentGroup, tool: String, live: Boolean, state: String, editable: Boolean) {
        val key = room.avatarKey(tool)
        val modifier = if (editable && tool in room.members) Modifier.testTag("group_profile_$tool")
            .clickable(onClickLabel = tr(R.string.agent_avatar_edit)) { editing = tool to key } else Modifier
        Face(key, tool, ReplyAvatarSize, if (live) GroupPortraitSlot.MESSAGE else GroupPortraitSlot.STILL,
            state, modifier, badge = false, inline = true)
    }

    @Composable
    override fun SessionPortrait(session: AgentGroupSession, size: Dp) {
        val key = AvatarSession(session.tool, session.conversation_id, session.session_id).key
        Face(key, session.tool, size, GroupPortraitSlot.COVER, session.state, Modifier, badge = true)
    }

    @Composable
    private fun Face(
        key: String, tool: String, size: Dp, slot: GroupPortraitSlot, state: String, modifier: Modifier,
        badge: Boolean = slot != GroupPortraitSlot.COVER && size >= 36.dp,
        inline: Boolean = false,
    ) {
        val who = custom(key, tool)
        val cover = slot == GroupPortraitSlot.COVER
        val progress = slot == GroupPortraitSlot.PROGRESS
        val label = who?.name ?: toolName(tool)
        val tile = modifier.semantics { contentDescription = label }
        if (who == null && (inline || progress)) {
            ToolIcon(tool, size = if (progress) 18.dp else ReplyIconSize, contentDescription = null, modifier = tile)
            return
        }
        if (who == null) {
            val background = if (cover && !badge) MaterialTheme.colorScheme.surface
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .09f)
            Box(tile.size(size).background(background, RoundedCornerShape(28)), contentAlignment = Alignment.Center) {
                ToolIcon(tool, size = size * .65f, contentDescription = null)
            }
            return
        }
        val live = if (slot == GroupPortraitSlot.STILL) null else remember(bridge, key) {
            AgentAvatarHub.controller(bridge, key, greet = false)
        }
        AgentAvatar(who, size, phase = if (live == null) "still" else memberPhase(state), controller = live,
            modifier = tile, badgeTool = tool.takeIf { badge },
            compactMotion = progress, thumbnail = progress,
            motionContext = if (cover) MotionContext.LIST else MotionContext.CHAT)
    }

    private fun memberPhase(state: String) = avatarPhase(null, approval = state == "approval",
        question = state == "input", running = state == "working")

    @Composable
    override fun MemberEditor(room: AgentGroup, active: Set<String>, states: Map<String, String>) {
        val mode = if (editingForm || editing != null) GroupReactionMode.INACTIVE else groupReactionMode()
        DisposableEffect(room.id, mode) {
            automaticRoom = room.id.takeIf { mode == GroupReactionMode.AUTOMATIC }
            onDispose { automaticRoom = null }
        }
        if (mode == GroupReactionMode.MODEL) BindGroupDecisions(
            room, active, states, decisions,
            identity = { tool -> custom(room.avatarKey(tool), tool) },
            controller = { tool -> controller(room, tool) },
        )
        if (!editingForm) for (tool in room.members) {
            val session = room.avatarKey(tool)
            // 原会话的工作与成长由普通会话驱动，避免两处同时结算或在退出群聊时重置动作。
            if (session.startsWith(AvatarSession.GROUP_PREFIX) && custom(session, tool) != null) key(session) {
                BindMemberWork(room, tool, controller(room, tool), tool in active, autoReact = mode == GroupReactionMode.AUTOMATIC)
            }
        }
        val (tool, session) = editing ?: return
        if (tool !in room.members || room.avatarKey(tool) != session) {
            LaunchedEffect(session) { editing = null }
            return
        }
        key(session) { Editor(room, tool, session) }
    }

    @Composable
    private fun BindMemberWork(
        room: AgentGroup, tool: String, live: AgentAvatarController, working: Boolean, autoReact: Boolean,
    ) {
        val replied = room.posts.lastOrNull { it.author == tool }
        var before by remember(live) { mutableLongStateOf(replied?.seq ?: -1L) }
        LaunchedEffect(working, room.run_id, replied?.seq) {
            val now = SystemClock.uptimeMillis()
            if (working && !live.prevRunningState) {
                before = replied?.seq ?: -1L
                live.turnStartMs = now
            }
            live.director.mind.work(working, now)
            if (live.prevRunningState && !working) {
                if (room.stage in listOf("stopped", "interrupted") || replied?.kind == "error") {
                    live.director.onInterrupted(now)
                } else {
                    live.director.onTurnFinished(now - live.turnStartMs, now, autoReact = autoReact)
                    if (replied != null && replied.seq > before && replied.text.isNotBlank()) {
                        store.learn(AvatarSession.member(room.id, tool), tool, Activity.BOND)
                    }
                }
                live.touchWake()
            }
            live.prevRunningState = working
        }
        DisposableEffect(live) {
            onDispose {
                live.director.mind.work(false, SystemClock.uptimeMillis())
                live.prevRunningState = false
            }
        }
    }

    @Composable
    private fun Editor(room: AgentGroup, tool: String, session: String) {
        val who = custom(session, tool)
        val peers = room.members.filterNot { it == tool }.map { other ->
            val key = room.avatarKey(other)
            key to (custom(key, other) ?: defaultAgentIdentity(other).copy(name = toolName(other)))
        }
        fun accept(change: Change) {
            if (editingForm) changes[session] = change else write(session, change)
            editing = null
        }
        CompositionLocalProvider(
            LocalAgentIdentities provides store,
            LocalAvatarBridgeId provides bridge,
            LocalSessionAvatarKey provides session,
            LocalAgentAvatarController provides if (editingForm) null else controller(room, tool),
        ) {
            AgentAvatarEditor(
                original = who ?: defaultAgentIdentity(tool).copy(name = toolName(tool)),
                hasCustom = who != null,
                groupPeers = peers, dismiss = { editing = null },
                save = { updated, visit -> accept(Change(updated, visit)) },
                clear = { accept(Change(null)) },
            )
        }
    }
}
