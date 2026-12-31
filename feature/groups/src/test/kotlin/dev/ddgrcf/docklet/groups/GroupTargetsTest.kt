package dev.ddgrcf.docklet.groups

import dev.ddgrcf.docklet.proto.v1.AgentGroupSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupTargetsTest {
    private val members = listOf("codex", "claude", "pi")

    @Test fun publicAliasesResolveToMemberIdsWithoutChangingTheBody() {
        val aliases = mapOf("小林" to "pi", "小林哥" to "codex")
        assertEquals(listOf("codex", "pi"), groupTargets("请@小林看看，@小林哥验收", emptySet(), members, aliases))
        assertNull(groupTargets("@小李", emptySet(), members, aliases))
    }

    @Test fun broadcast() {
        assertEquals(emptyList<String>(), groupTargets("Pi 和 a@codex.dev", emptySet(), members))
    }

    @Test fun composeTargets() {
        assertEquals(listOf("pi"), groupTargets("请@Pi看看", emptySet(), members))
        assertEquals(listOf("codex", "pi"), groupTargets("1.@Pi\n-@Codex", emptySet(), members))
        assertEquals(listOf("codex", "pi"), groupTargets("（＠Pi@Codex）", emptySet(), members))
        assertEquals(listOf("pi"), groupTargets("发给a.b+q@codex.dev，请@pi看看", emptySet(), members))
        assertEquals(listOf("codex", "pi"), groupTargets("@Pi、@Codex", emptySet(), members))
        assertEquals(listOf("codex", "pi"), groupTargets("＠Pi，讨论下\n@CODEX", setOf("pi"), members))
    }

    @Test fun unknownNeverBroadcasts() {
        assertNull(groupTargets("请@不存在", emptySet(), members))
        assertNull(groupTargets("@小王", emptySet(), members))
        assertNull(groupTargets("@other", emptySet(), members))
        assertNull(groupTargets("你好", setOf("removed"), members))
    }

    @Test fun typingAtOnlyOffersCandidatesAtTheCaret() {
        val names = members + "小林"
        assertEquals(2..2, mentionQuery("看看@，谢谢", 3, names))
        assertEquals(0..1, mentionQuery("＠小", 2, names))
        assertEquals(0..1, mentionQuery("@C", 2, names))
        assertNull(mentionQuery("@Pi", 3, names))
        assertNull(mentionQuery("a@c", 3, names))
        assertNull(mentionQuery("a@codex.dev", 2, names))
        assertNull(mentionQuery("@codex", 3, names))
    }

    @Test fun fileReferencesAreNotMisreadAsUnknownMembers() {
        assertEquals(emptyList<String>(), groupTargets("请看 @src/main/App.kt 和 @README.md", emptySet(), members))
        assertEquals(listOf("pi"), groupTargets("请@Pi看看 @src/ui/GroupChat.kt", emptySet(), members))
        assertEquals(listOf("pi"), groupTargets("交给 @pi.", emptySet(), members))
    }

    @Test fun aPathAfterAnAddressCannotTurnADirectMessageIntoABroadcast() {
        val aliases = mapOf("小派" to "pi", "小派哥" to "codex")
        for (text in listOf(
            "@Pi请看@src/App.kt", "@Pi请看src/App.kt", "请＠小派检查README.md",
            "请@小派看@README.md", "@Pi，src/ui/App.kt", "@Pi.请看src/App.kt", "@Pi看看https://example.org/a",
        )) {
            assertEquals(text, listOf("pi"), groupTargets(text, emptySet(), members, aliases))
            assertEquals(text, listOf("pi"), groupTargets(text, emptySet(), members, aliases, allowUnknown = true))
        }
        assertEquals(listOf("codex", "pi"), groupTargets("@Pi＠小派哥请看@src/App.kt", emptySet(), members, aliases))
        val text = "👋＠小派请看@src/App.kt"
        assertEquals(listOf(MentionRange(2, 5, "pi")), mentionRanges(text, aliases, members))
        assertNull(groupTargets("@未知请看@src/App.kt", emptySet(), members, aliases))
    }

    @Test fun fileNamesEmailsAndSelectedMembersRemainIndependent() {
        val aliases = mapOf("小派" to "pi")
        val text = "发给 dev@pi.org，附上 @pi/README.md、@codex.kt 和 @小派/界面.kt"
        assertEquals(emptyList<String>(), groupTargets(text, emptySet(), members, aliases))
        assertEquals(listOf("claude"), groupTargets(text, setOf("claude"), members, aliases))
        assertEquals(listOf("claude", "pi"), groupTargets("@Pi请查@src/App.kt", setOf("claude"), members))
        assertNull(groupTargets("@Pi请查src/App.kt", setOf("removed"), members))
    }

    @Test fun pathsDoNotLookUpANullAlias() {
        val aliases = sortedMapOf("Pi" to "pi", "Codex" to "codex")
        assertEquals(listOf("pi"), groupTargets("@Pi请看@src/App.kt", emptySet(), members, aliases))
        assertEquals(emptyList<String>(), groupTargets("@src/App.kt", emptySet(), members, aliases))
    }

    @Test fun changingAgentReferencesStartsANewSubmission() {
        val draft = GroupDraft()
        draft.references.value = listOf("first")
        val first = draft.requestId(emptyList())
        assertEquals(first, draft.requestId(emptyList()))
        draft.references.value = listOf("second")
        assertTrue(first != draft.requestId(emptyList()))
        draft.sent()
        assertTrue(draft.references.value.isEmpty())
    }

    @Test fun extraMentionsRankFilesBeforeExternalOnlineAgents() {
        val files = listOf(
            GroupFileSuggestion("src/ui/ChatComposer.kt", 1200L),
            GroupFileSuggestion("README.md", 400L),
        )
        val external = listOf(
            AgentGroupSession(tool = "codex", session_id = "ext-1", title = "Chat Debug", cwd = "/repo/app"),
            AgentGroupSession(tool = "claude", session_id = "ext-2", title = "Docs", cwd = "/repo/docs"),
        )
        val ranked = rankGroupExtraMentions("chat", files, external, excludedSessionIds = setOf("ext-2"))
        assertEquals(2, ranked.size)
        assertTrue(ranked[0] is GroupExtraMention.File)
        assertTrue(ranked[1] is GroupExtraMention.ExternalAgent)
        assertEquals("ext-1", (ranked[1] as GroupExtraMention.ExternalAgent).session.session_id)
    }
}
