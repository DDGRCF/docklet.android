package dev.ddgrcf.docklet

import dev.ddgrcf.docklet.data.metadata.MetadataKey
import dev.ddgrcf.docklet.data.projects.ProjectRepository
import dev.ddgrcf.docklet.data.projects.ProjectSnapshot
import dev.ddgrcf.docklet.data.projects.ConversationProject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import dev.ddgrcf.docklet.data.projects.ConversationOrder
import dev.ddgrcf.docklet.data.projects.PreferenceProjectRepository
import dev.ddgrcf.docklet.data.projects.removeMember
import dev.ddgrcf.docklet.data.projects.sessionMemberKey
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.docklet.proto.v1.AgentGroup
import dev.ddgrcf.docklet.proto.v1.AgentGroupMember
import dev.ddgrcf.docklet.proto.v1.AgentGroupResponse
import dev.ddgrcf.docklet.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GroupSessionLinksTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val bridge = "synthetic-workstation"
    private fun store(id: String = bridge) =
        ConversationProjectsState(PreferenceProjectRepository(context.getSharedPreferences("conversation_view", 0), id))
    private val identities by lazy { AgentIdentities(context, bridge) }
    private val pi = AgentGroupMember(tool = "pi", session_id = "p", conversation_id = "one")
    private val codex = AgentGroupMember(tool = "codex", session_id = "c", conversation_id = "one", automatic = true)
    private val claude = AgentGroupMember(tool = "claude", session_id = "a", conversation_id = "two", automatic = true)
    private val group = AgentGroup(id = "chat-1", name = "项目验收", members = listOf("pi", "codex", "claude"))

    private fun AgentGroupMember.key() = sessionMemberKey(tool, session_id, conversation_id)
    private fun update(state: ConversationProjectsState, vararg profiles: AgentGroupMember) {
        state.accept(AgentGroupResponse(group = group.copy(profiles = profiles.toList())), identities, listing = false)
    }

    @Test fun onlyUnassignedMembersJoinAndAsyncStartsShareOneProject() {
        val state = store()
        val original = ConversationProject("manual", "项目验收", setOf(pi.key()), tint = "青")
        state.save(listOf(original))
        update(state, pi, codex.copy(conversation_id = "_pending_c"))
        assertEquals(listOf(original), state.snapshot.projects)
        update(state, pi, codex)
        assertEquals(original, state.snapshot.projects.first())
        assertEquals("项目验收 (2)", state.snapshot.projects.last().name)
        assertEquals(setOf(codex.key()), state.snapshot.projects.last().members)
        val project = state.snapshot.projects.last()
        state.save(listOf(original, project.copy(name = "我的验收")))
        state.accept(AgentGroupResponse(groups = listOf(group.copy(profiles = listOf(pi, claude, codex)))), identities, true)
        val reloaded = store()
        assertEquals(listOf(original, project.copy(name = "我的验收", members = setOf(codex.key(), claude.key()))), reloaded.snapshot.projects)
        assertTrue(store("other-station").snapshot.projects.isEmpty())
    }

    @Test fun membershipOrderAndGroupBindingsSurviveOneReload() {
        val state = store()
        update(state, pi, codex)
        val folder = state.snapshot.projects.single()
        val order = ConversationOrder(mapOf("" to listOf("folder:${folder.id}", pi.key()), folder.id to listOf(codex.key())))
        state.save(state.snapshot.projects.removeMember(pi.key()), order)
        val restored = store()
        assertEquals(state.snapshot, restored.snapshot)
        update(restored, pi, codex)
        assertEquals(state.snapshot, restored.snapshot)
        assertTrue(store("other-station").snapshot.order.scopes.isEmpty())
    }

    @Test fun remoteRefreshDoesNotEchoOrOverrideTheDragAndStaleCallbacksAreIgnored() = runTest {
        val updatesFlow = MutableStateFlow<Map<MetadataKey, String?>>(emptyMap())
        var published = 0
        var persisted = ProjectSnapshot()
        val state = ConversationProjectsState(object : ProjectRepository {
            override val updates = updatesFlow
            override fun read() = persisted
            override fun write(previous: ProjectSnapshot, next: ProjectSnapshot) { persisted = next }
            override fun publish(previous: ProjectSnapshot, next: ProjectSnapshot) { published++ }
        })
        val old = state.snapshot
        val name = MetadataKey("project.name", "a")
        val paused = backgroundScope.launch { state.collectUpdates { false } }
        updatesFlow.value = mapOf(name to "First")
        testScheduler.runCurrent()
        assertEquals(old, state.snapshot)
        paused.cancel()
        updatesFlow.value = mapOf(name to "Second")
        backgroundScope.launch { state.collectUpdates { true } }
        testScheduler.runCurrent()
        assertEquals("Second", persisted.projects.single().name)
        state.save(emptyList(), base = old)
        assertEquals("Second", state.snapshot.projects.single().name)
        assertEquals(0, published)
        state.save(emptyList())
        assertEquals(1, published)
        assertTrue(persisted.projects.isEmpty())
    }

    @Test fun manualMovesUnlinkingAndDeletionNeverStealOrRemoveMembers() {
        val state = store()
        update(state, pi, codex)
        val project = state.snapshot.projects.single()
        state.save(state.snapshot.projects.removeMember(pi.key()))
        val reloaded = store()
        update(reloaded, pi, codex)
        assertEquals(setOf(codex.key()), reloaded.snapshot.projects.single().members)
        reloaded.save(emptyList())
        update(reloaded, pi, codex)
        assertTrue(reloaded.snapshot.projects.isEmpty())
        update(reloaded, pi, codex, claude)
        assertEquals(setOf(claude.key()), reloaded.snapshot.projects.single().members)
        assertEquals(project.id, reloaded.snapshot.projects.single().id)
        update(reloaded, pi, codex)
        reloaded.accept(AgentGroupResponse(), identities, true)
        assertEquals(setOf(claude.key()), reloaded.snapshot.projects.single().members)
    }

    @Test fun pendingOwnershipIsPreservedAndToolsCannotAliasOneAnother() {
        val state = store()
        val prior = ConversationProject("personal", "已有工程", setOf(sessionMemberKey(pi.tool, pi.session_id, null)))
        state.save(listOf(prior))
        update(state, pi, codex)
        assertEquals(prior, state.snapshot.projects.first())
        assertEquals(setOf(codex.key()), state.snapshot.projects.last().members)
        assertFalse(pi.key() in state.snapshot.projects.last().members)
    }

    @Test fun onlyChosenAvatarTransfersToANewAutomaticSessionAndClearingIsPermanent() {
        val state = store()
        val pending = AvatarSession.member(group.id, "codex")
        val chosen = AgentIdentity("codex", 20, "小林", "验收")
        identities.save(pending, chosen)
        update(state, pi, codex)
        val bound = group.copy(profiles = listOf(codex, pi))
        val canonical = AvatarSession("codex", "one", "another-sid").key
        assertEquals(canonical, bound.avatarKey("codex"))
        assertNull(identities.getOrNull(pending))
        assertNull(identities.getOrNull(bound.avatarKey("pi")))
        assertEquals(chosen.name, identities.getOrNull(canonical)?.name)
        assertEquals(chosen.bio, identities.getOrNull(canonical)?.bio)
        assertEquals(chosen.portrait, identities.getOrNull(canonical)?.portrait)
        identities.clear(canonical)
        update(state, pi, codex)
        assertNull(identities.getOrNull(canonical))
        assertNull(identities.getOrNull(pending))
    }

    @Test fun existingAndNewlyInvitedSessionsKeepTheirOwnIdentityAcrossUnlinkAndDelete() {
        val state = store()
        val piKey = AvatarSession("pi", "one", "p").key
        val codexKey = AvatarSession("codex", "one", "c").key
        identities.save(piKey, AgentIdentity("pi", 20, "原来的"))
        identities.save(codexKey, AgentIdentity("codex", 23, "已经改过"))
        for (profile in listOf(pi, codex, claude)) {
            identities.save(AvatarSession.member(group.id, profile.tool), AgentIdentity(profile.tool, 22, "群内的"))
        }
        update(state, pi, codex, claude.copy(automatic = false))
        assertNull(identities.getOrNull(AvatarSession("claude", "two", "a").key))
        WorkstationGroupAvatars(bridge, identities).forget(group.id, group.members)
        assertEquals("原来的", identities.getOrNull(piKey)?.name)
        assertEquals("已经改过", identities.getOrNull(codexKey)?.name)
    }
}
