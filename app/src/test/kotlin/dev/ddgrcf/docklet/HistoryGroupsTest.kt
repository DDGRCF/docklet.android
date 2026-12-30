package dev.ddgrcf.docklet

import dev.ddgrcf.docklet.core.store.HistoryEntity
import dev.ddgrcf.docklet.nav.historyPreview
import dev.ddgrcf.docklet.ui.historyGroups
import dev.ddgrcf.docklet.ui.withPreviousHistory
import dev.ddgrcf.docklet.ui.sessionRelations
import dev.ddgrcf.docklet.ui.historyWithLiveTitles
import dev.ddgrcf.docklet.core.store.SessionEntity
import dev.ddgrcf.docklet.vm.liveConversations
import dev.ddgrcf.docklet.vm.liveKey
import dev.ddgrcf.docklet.data.syncHistoryPages
import dev.ddgrcf.docklet.proto.v1.Conversation
import dev.ddgrcf.docklet.proto.v1.HistoryEntry
import dev.ddgrcf.docklet.proto.v1.HistoryRelation
import dev.ddgrcf.docklet.proto.v1.ListHistoryResponse
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryGroupsTest {
    @Test fun completeHistoryFollowsOpaqueCursorsAndKeepsReadOnlyChildren() = runTest {
        val received = mutableListOf<HistoryEntity>()
        val tokens = listOf("", "opaque.1", "opaque.2", "opaque.3")
        var calls = 0
        syncHistoryPages("b", "pi", "/repo", fetch = { req ->
            assertEquals("pi", req.tool)
            assertEquals("/repo", req.cwd)
            assertEquals(tokens[calls], req.page_token)
            val start = calls++ * 100
            ListHistoryResponse(entries = List(minOf(100, 321 - start)) { index ->
                val id = start + index
                HistoryEntry(tool = "pi", cwd = "/repo", conversation = Conversation(id = "id$id", resumable = true),
                    parent_id = "id0", relation = if (id == 320) HistoryRelation.HISTORY_RELATION_SUBAGENT
                        else HistoryRelation.HISTORY_RELATION_UNSPECIFIED)
            }, next_page_token = tokens.getOrNull(calls).orEmpty())
        }) { received.addAll(it) }
        assertEquals(321, received.size)
        assertEquals("id320", received.last().convId)
        assertEquals(false, received.last().resumable)
        assertEquals(true, received.first().resumable)
    }

    @Test fun incompleteSyncKeepsCompletedPagesAndStopsAtRepeatedCursor() = runTest {
        for (disconnect in listOf(true, false)) {
            var calls = 0
            val received = mutableListOf<HistoryEntity>()
            val failure = runCatching {
                syncHistoryPages("b", "", "", fetch = {
                    calls++
                    check(calls <= 2)
                    if (calls == 2 && disconnect) throw java.io.IOException()
                    ListHistoryResponse(entries = listOf(HistoryEntry(tool = "pi",
                        conversation = Conversation(id = "$calls"))), next_page_token = "same")
                }) { received.addAll(it) }
            }.exceptionOrNull()
            assertEquals(2, calls)
            assertEquals(if (disconnect) 1 else 2, received.size)
            assertEquals(if (disconnect) java.io.IOException::class.java else IllegalStateException::class.java,
                failure?.javaClass)
        }
    }

    private val root = HistoryEntity("b", "p", "pi", "/", "主会话", null, 1L, null)
    private val child = root.copy(convId = "c", parentId = "p", relation = "subagent", resumable = true)

    private val live = SessionEntity("b", "sid", "pi", "/", "实时标题", "p", true, 1, 1)

    @Test fun interruptedSessionIsReadOnlyUntilMatchedByBridgeToolAndConversation() {
        val previous = live.copy(live = false)
        val fallback = withPreviousHistory("b", listOf(root.copy(bridgeId = "other")), listOf(previous)).single()
        assertEquals(live.title, fallback.title)
        assertEquals(false, fallback.resumable)
        assertEquals(null, fallback.liveSid)
        val authoritative = root.copy(resumable = true)
        assertEquals(listOf(authoritative), withPreviousHistory("b", listOf(authoritative), listOf(previous)))
        assertEquals(2, withPreviousHistory("b", listOf(root.copy(tool = "codex")), listOf(previous)).size)
    }

    @Test fun titleFollowsOnlyTheSameLiveConversation() {
        val other = root.copy(bridgeId = "elsewhere")
        val tool = root.copy(tool = "codex")
        val rows = listOf(root, other, tool, child)
        fun titles(session: SessionEntity) = historyWithLiveTitles(rows, liveConversations(listOf(session)))
        assertEquals(listOf(root.copy(title = live.title), other, tool, child), titles(live))
        assertEquals(rows, titles(live.copy(title = live.sid)))
        assertEquals(rows, titles(live.copy(title = live.convId)))
        assertEquals(rows, titles(live.copy(title = "pi")))
        assertEquals(rows, titles(live.copy(title = " ")))
        assertEquals(rows, titles(live.copy(live = false)))
        assertEquals(rows, titles(live.copy(convId = "new")))
    }

    @Test fun liveParentOutsideHistoryPageStillShowsNestedChildren() {
        val fork = child.copy(convId = "f", parentId = "c", relation = "fork")
        val foreign = child.copy(bridgeId = "other")
        val unrelated = child.copy(tool = "codex")
        val families = sessionRelations(listOf(child, foreign, unrelated, fork), listOf(live))
        val family = requireNotNull(families[live.liveKey()])
        assertEquals(live.title, family.main.title)
        assertEquals(listOf(child, fork), family.related)
        val loop = sessionRelations(listOf(root.copy(relation = "fork", parentId = "c"), child), listOf(live))
        assertEquals(listOf(child), loop.values.single().related)
    }

    @Test
    fun onlyResumableIndependentBranchesOfferRestore() {
        assertEquals(false, historyPreview(child).historyResumable)
        assertEquals(true, historyPreview(child.copy(relation = "fork")).historyResumable)
        assertEquals(false, historyPreview(child.copy(relation = "fork", resumable = false)).historyResumable)
    }

    @Test
    fun missingOrUnrelatedParentDoesNotHideChild() {
        val rows = listOf(root.copy(tool = "codex"), root.copy(bridgeId = "other"), child)
        assertEquals(rows, historyGroups(rows).map { it.main })
    }

    @Test
    fun cyclesAndDeepChainsStayNavigable() {
        val cycle = listOf(root.copy(parentId = "c", relation = "fork"), child)
        assertEquals(listOf(child), historyGroups(cycle).single().related)
        val chain = List(2000) { child.copy(convId = "$it", parentId = (it - 1).toString()) }
        val result = historyGroups(chain.reversed()).single()
        assertEquals(chain.first(), result.main)
        assertEquals(chain.drop(1).reversed(), result.related)
        assertEquals(chain, historyGroups(chain, searching = true).map { it.main })
    }
}
