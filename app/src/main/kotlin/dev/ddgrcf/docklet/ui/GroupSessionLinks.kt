package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.data.metadata.MetadataSync
import dev.ddgrcf.docklet.data.projects.applyRemote
import dev.ddgrcf.docklet.data.projects.hasPlacement
import dev.ddgrcf.docklet.data.projects.ConversationOrder
import dev.ddgrcf.docklet.data.projects.ConversationProject
import dev.ddgrcf.docklet.data.projects.PreferenceProjectRepository
import dev.ddgrcf.docklet.data.projects.ProjectGroup
import dev.ddgrcf.docklet.data.projects.ProjectRepository
import dev.ddgrcf.docklet.data.projects.ProjectSnapshot
import dev.ddgrcf.docklet.data.projects.sessionMemberKey
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.ddgrcf.docklet.proto.v1.AgentGroupMember
import dev.ddgrcf.docklet.proto.v1.AgentGroupRequest
import dev.ddgrcf.docklet.proto.v1.AgentGroupResponse
import dev.ddgrcf.docklet.vm.BridgeViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr

/** 将仓库快照暴露给 Compose。群成员身份和工程归属分别处理。 */
internal class ConversationProjectsState(private val repository: ProjectRepository) {
    var snapshot by mutableStateOf(repository.read())
        private set

    private fun commit(next: ProjectSnapshot, local: Boolean = true) {
        val previous = snapshot
        if (next == previous) return
        snapshot = next
        repository.write(previous, next)
        if (local) repository.publish(previous, next)
    }

    fun save(projects: List<ConversationProject>, order: ConversationOrder = snapshot.order, base: ProjectSnapshot = snapshot) {
        if (snapshot !== base) return
        commit(base.copy(projects = projects, order = order))
    }

    /** 拖动期间保留原有命中区域。重新收集时只采纳最新值，不重放中间快照。 */
    suspend fun collectUpdates(canApply: () -> Boolean) {
        val updates = repository.updates ?: return
        updates.collect {
            if (canApply()) commit(snapshot.applyRemote(updates.value), local = false)
        }
    }

    fun accept(response: AgentGroupResponse, identities: AgentIdentities, listing: Boolean) {
        val rooms = if (listing) response.groups else listOfNotNull(response.group)
        if (rooms.isEmpty() && !listing) return
        val fields = repository.updates?.value.orEmpty()
        val groups = rooms.map { room ->
            val links = room.profiles.filter { it.tool in room.members && it.confirmed() }.map { member ->
                identities.bindGroup(room.id, member)
                val key = sessionMemberKey(member.tool, member.session_id, member.conversation_id)
                ProjectGroup.Link(
                    key, sessionMemberKey(member.tool, member.session_id, null), fields.hasPlacement(key),
                )
            }
            ProjectGroup(room.id, room.name, links)
        }
        commit(snapshot.acceptGroups(groups, listing, tr(R.string.docklet_new_project)))
    }
}

@Composable
internal fun rememberConversationProjects(bridge: String, demo: Boolean = false): ConversationProjectsState {
    val context = LocalContext.current.applicationContext
    return remember(context, bridge, demo) {
        val sync = if (!demo && bridge.isNotBlank()) MetadataSync.forBridge(context, bridge) else null
        ConversationProjectsState(PreferenceProjectRepository(
            context.getSharedPreferences("conversation_view", 0), bridge, readOnly = demo, sync = sync,
        ))
    }
}

private fun AgentGroupMember.confirmed() = tool.isNotBlank() && session_id.isNotBlank() &&
    conversation_id.isNotBlank() && !conversation_id.startsWith("_pending_")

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
                val pending = reply.groups.any { room ->
                    // 旁听者可能在首个答复完成后才启动，不能看到首位成员已绑定就退出同步。
                    room.run_id.isNotBlank() && (room.stage == "answer" || room.stage == "review") && room.members.any { tool ->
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
