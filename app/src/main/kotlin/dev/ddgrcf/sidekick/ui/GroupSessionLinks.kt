package dev.ddgrcf.sidekick.ui

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.proto.v1.AgentGroupMember
import dev.ddgrcf.sidekick.proto.v1.AgentGroupRequest
import dev.ddgrcf.sidekick.proto.v1.AgentGroupResponse
import dev.ddgrcf.sidekick.vm.BridgeViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 会话列表、手动工程管理和入群操作共用这一份状态。工程归属与工作目录无关。 */
internal class ConversationProjectsState(context: Context, bridge: String, private val demo: Boolean = false) {
    private val prefs = context.getSharedPreferences("conversation_view", 0)
    private val storageKey = "projects:$bridge"
    private val bindingsKey = "group-members:$bridge"
    var value by mutableStateOf(prefs.getString(storageKey, null)
        ?.let { Json.decodeFromString<List<ConversationProject>>(it) }.orEmpty())
        private set
    private var seen = prefs.getString(bindingsKey, null)
        ?.let { Json.decodeFromString<Map<String, Set<String>>>(it) }.orEmpty()

    fun save(next: List<ConversationProject>) {
        if (value == next) return
        value = next
        if (!demo) prefs.edit().putString(storageKey, Json.encodeToString(next)).apply()
    }

    /** 只对首次出现的正式关联分组，后续刷新不会撤销用户的移出、删除、改名或跨工程操作。 */
    fun accept(response: AgentGroupResponse, identities: AgentIdentities, listing: Boolean) {
        val rooms = if (listing) response.groups else listOfNotNull(response.group)
        if (rooms.isEmpty() && !listing) return
        var next = value
        val updated = if (listing) mutableMapOf<String, Set<String>>() else seen.toMutableMap()
        for (room in rooms) {
            val linked = room.profiles.filter { it.tool in room.members && it.confirmed() }
            val members = linked.mapTo(mutableSetOf()) { it.projectKey() }
            if (members.isEmpty()) updated.remove(room.id) else updated[room.id] = members
            for (member in linked) {
                identities.bindGroup(room.id, member)
            }
            val fresh = linked.filterNot { it.projectKey() in seen[room.id].orEmpty() }
            if (fresh.isNotEmpty()) next = next.admit(room, fresh)
        }
        if (updated == seen && next == value) return
        seen = updated
        value = next
        if (!demo) prefs.edit().putString(storageKey, Json.encodeToString(next))
            .putString(bindingsKey, Json.encodeToString(seen)).apply()
    }
}

@Composable
internal fun rememberConversationProjects(bridge: String, demo: Boolean = false): ConversationProjectsState {
    val context = LocalContext.current.applicationContext
    return remember(context, bridge, demo) { ConversationProjectsState(context, bridge, demo) }
}

private fun AgentGroupMember.confirmed() = tool.isNotBlank() && session_id.isNotBlank() &&
    conversation_id.isNotBlank() && !conversation_id.startsWith("_pending_")

private fun AgentGroupMember.projectKey() = sessionMemberKey(tool, session_id, conversation_id)

private fun List<ConversationProject>.admit(room: AgentGroup, fresh: List<AgentGroupMember>): List<ConversationProject> {
    val occupied = flatMapTo(mutableSetOf()) { it.members }
    val unowned = fresh.filterNot {
        it.projectKey() in occupied || sessionMemberKey(it.tool, it.session_id, null) in occupied
    }.mapTo(linkedSetOf()) { it.projectKey() }
    if (unowned.isEmpty()) return this
    val id = "group:${room.id}"
    val prior = firstOrNull { it.id == id }
    // 名称相同也不能并入不相关的手建工程。点名一位时就要保留单成员工程。
    if (prior == null) return this + ConversationProject(id, projectTitle(room.name, this), unowned)
    return map { if (it.id == id) it.copy(members = it.members + unowned) else it }
}

/** 用户发完消息立刻返回列表时，Bridge 可能还在启动工作会话。只在可见时补读，不发送任务。 */
@Composable
internal fun SyncGroupSessions(
    bridge: String, vm: BridgeViewModel, projects: ConversationProjectsState, identities: AgentIdentities,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(bridge, vm, lifecycle, projects, identities) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var waited = 0L
            val refreshed = mutableSetOf<String>()
            while (true) {
                val reply = try {
                    vm.agentGroup(bridge, AgentGroupRequest(action = "list"))
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { break }
                currentCoroutineContext().ensureActive()
                projects.accept(reply, identities, listing = true)
                val live = vm.sessionSnapshot.value?.takeIf { it.bridgeId == bridge }?.rows.orEmpty()
                val links = reply.groups.flatMap { it.profiles }.filter { it.confirmed() }
                if (links.any { p ->
                    live.none { it.tool == p.tool && it.sid == p.session_id && it.convId == p.conversation_id } &&
                        reply.sessions.any { it.session_id == p.session_id && it.conversation_id == p.conversation_id } &&
                        refreshed.add(p.session_id)
                }) vm.refreshSessionsQuietly(bridge)
                val pending = reply.auto_sessions_supported && reply.groups.any { room ->
                    // 旁听者可能在首个答复完成后才启动，不能看到首位成员已绑定就退出同步。
                    val candidates = if (reply.listeners_supported) room.members else room.speakers
                    room.run_id.isNotBlank() && (room.stage == "answer" || room.stage == "review") && candidates.any { tool ->
                        val member = room.profiles.firstOrNull { it.tool == tool }
                        member == null || !member.confirmed() || (member.automatic &&
                            reply.sessions.none { it.session_id == member.session_id && it.conversation_id == member.conversation_id })
                    }
                }
                if (!pending || waited >= 90_000L) break
                val gap = if (waited < 5_000L) 1_000L else 5_000L
                delay(gap)
                waited += gap
            }
        }
    }
}
