package dev.ddgrcf.docklet.groups

import dev.ddgrcf.docklet.proto.v1.AgentGroup
import dev.ddgrcf.docklet.proto.v1.AgentGroupPost
import org.junit.Assert.assertEquals
import org.junit.Test

class GroupAvatarsTest {
    @Test fun latestMessageIsLiveOnlyWhenTheSameMemberHasNoTypingRow() {
        val room = AgentGroup(members = listOf("pi", "codex"), posts = listOf(
            AgentGroupPost(author = "pi", seq = 1),
            AgentGroupPost(author = "codex", seq = 2),
            AgentGroupPost(author = "pi", seq = 3),
            AgentGroupPost(author = "claude", seq = 4),
            AgentGroupPost(author = "human", seq = 5),
        ))
        assertEquals(mapOf("pi" to 3L, "codex" to 2L), room.livePortraits(emptySet()))
        assertEquals(mapOf("pi" to 3L), room.livePortraits(setOf("codex")))
    }

    @Test fun onlyCurrentSpeakersAreTyping() {
        val room = AgentGroup(run_id = "run", members = listOf("pi", "codex"), speakers = listOf("pi", "unknown"))
        assertEquals(setOf("pi"), room.activeMembers())
        assertEquals(emptySet<String>(), room.copy(run_id = "").activeMembers())
        assertEquals(emptySet<String>(), room.copy(speakers = emptyList()).activeMembers())
    }
}
