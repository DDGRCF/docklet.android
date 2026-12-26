package dev.ddgrcf.sidekick

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.proto.v1.AgentGroupMember
import dev.ddgrcf.sidekick.proto.v1.AgentGroupResponse
import dev.ddgrcf.sidekick.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GroupSessionLinksTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val bridge = "synthetic-workstation"
    private fun store() = ConversationProjectsState(context, bridge)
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
        assertEquals(listOf(original), state.value)
        update(state, pi, codex)
        assertEquals(original, state.value.first())
        assertEquals("项目验收 (2)", state.value.last().name)
        assertEquals(setOf(codex.key()), state.value.last().members)
        val project = state.value.last()
        state.save(listOf(original, project.copy(name = "我的验收")))
        state.accept(AgentGroupResponse(groups = listOf(group.copy(profiles = listOf(pi, claude, codex)))), identities, true)
        val reloaded = store()
        assertEquals(listOf(original, project.copy(name = "我的验收", members = setOf(codex.key(), claude.key()))), reloaded.value)
        assertTrue(ConversationProjectsState(context, "other-station").value.isEmpty())
    }

    @Test fun manualMovesUnlinkingAndDeletionNeverStealOrRemoveMembers() {
        val state = store()
        update(state, pi, codex)
        val project = state.value.single()
        state.save(state.value.removeMember(pi.key()))
        val reloaded = store()
        update(reloaded, pi, codex)
        assertEquals(setOf(codex.key()), reloaded.value.single().members)
        reloaded.save(emptyList())
        update(reloaded, pi, codex)
        assertTrue(reloaded.value.isEmpty())
        update(reloaded, pi, codex, claude)
        assertEquals(setOf(claude.key()), reloaded.value.single().members)
        assertEquals(project.id, reloaded.value.single().id)
        update(reloaded, pi, codex)
        reloaded.accept(AgentGroupResponse(), identities, true)
        assertEquals(setOf(claude.key()), reloaded.value.single().members)
    }

    @Test fun pendingOwnershipIsPreservedAndToolsCannotAliasOneAnother() {
        val state = store()
        val prior = ConversationProject("personal", "已有工程", setOf(sessionMemberKey(pi.tool, pi.session_id, null)))
        state.save(listOf(prior))
        update(state, pi, codex)
        assertEquals(prior, state.value.first())
        assertEquals(setOf(codex.key()), state.value.last().members)
        assertFalse(pi.key() in state.value.last().members)
    }

    @Test fun onlyChosenAvatarTransfersToANewAutomaticSessionAndClearingIsPermanent() {
        val state = store()
        val pending = AvatarSession.member(group.id, "codex")
        val chosen = AgentIdentity("codex", 3, "小林", "验收")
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
        identities.save(piKey, AgentIdentity("pi", 3, "原来的"))
        identities.save(codexKey, AgentIdentity("codex", 5, "已经改过"))
        for (profile in listOf(pi, codex, claude)) {
            identities.save(AvatarSession.member(group.id, profile.tool), AgentIdentity(profile.tool, 2, "群内的"))
        }
        update(state, pi, codex, claude.copy(automatic = false))
        assertNull(identities.getOrNull(AvatarSession("claude", "two", "a").key))
        WorkstationGroupAvatars(bridge, identities).forget(group.id, group.members)
        assertEquals("原来的", identities.getOrNull(piKey)?.name)
        assertEquals("已经改过", identities.getOrNull(codexKey)?.name)
    }
}
