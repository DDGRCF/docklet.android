package dev.ddgrcf.docklet.data

import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.docklet.core.store.DockletDatabase
import dev.ddgrcf.docklet.proto.v1.*
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TranscriptRecoveryTest {
    private val db = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(), DockletDatabase::class.java,
    ).allowMainThreadQueries().build()
    private val dao = db.messageDao()
    private fun row(n: Long) = Message(seq = n, id = "m$n", created_unix_ms = n)
    private val page = GetMessagesResponse(messages = (3L..5L).map(::row), latest_seq = 5, has_more = true)
    private val proof = GetMessagesResponse(latest_seq = 5, reset_reason = ResetReason.RESET_REASON_CURSOR_AHEAD)
    private val requests = mutableListOf<GetMessagesRequest>()
    private var reply: suspend (GetMessagesRequest) -> GetMessagesResponse = { if (it.after_seq == null) page else proof }
    private val repo = TranscriptRepository(db, Json) { _, build ->
        val query = requireNotNull(build(1).get_messages)
        requests.add(query)
        Frame(messages = reply(query))
    }

    @After fun close() = db.close()

    private suspend fun seed() = repo.saveIncomingMessages("b", "c", "old", (1L..9L).map(::row))
    private suspend fun reset() = repo.fetchMessages("b", "tool", "c", "new", replaceTail = true)

    @Test fun verifiedShorterTailPreservesPrefixAndAcceptsNextPush() = runBlocking {
        seed()
        assertTrue(reset())
        assertEquals(2, requests.size)
        assertEquals(9L, requests.last().after_seq)
        assertEquals(MessageAnchor(seq = 5, message_id = "m5"), requests.last().anchor)
        assertEquals(5L, dao.maxSeq("b", "c"))
        repo.saveIncomingMessages("b", "c", "new", listOf(row(6).copy(id = "replacement")))
        val rows = dao.latestMessages("b", "c", 20)
        assertEquals((6L downTo 1L).toList(), rows.map { it.seq })
        assertEquals("replacement", rows.first().messageId)
    }

    @Test fun changingOrUnverifiedHistoryKeepsLocalTail() = runBlocking {
        seed()
        for (response in listOf(
            proof.copy(latest_seq = 6),
            proof.copy(reset_reason = ResetReason.RESET_REASON_NONE),
            proof.copy(reset_reason = ResetReason.RESET_REASON_HISTORY_REWRITE),
            proof.copy(has_more = true),
            proof.copy(messages = listOf(row(6))),
        )) {
            reply = { if (it.after_seq == null) page else response }
            kotlin.test.assertFailsWith<IllegalStateException> { reset() }
            assertEquals(9L, dao.maxSeq("b", "c"))
        }
    }

    @Test fun pushBelowCachedMaximumDuringVerificationSurvives() = runBlocking {
        seed()
        reply = {
            if (it.after_seq == null) page else {
                repo.saveIncomingMessages("b", "c", "new", listOf(row(7).copy(id = "live")))
                proof
            }
        }
        kotlin.test.assertFailsWith<IllegalStateException> { reset() }
        assertEquals("live", dao.rowsAt("b", "c", listOf(7L)).single().messageId)
        assertEquals(9L, dao.maxSeq("b", "c"))
    }

    @Test fun incrementalResetAlsoRecoversAndNormalRefreshNeedsNoProbe() = runBlocking {
        seed()
        reply = { when (it.after_seq) {
            8L -> page.copy(reset_reason = ResetReason.RESET_REASON_HISTORY_REWRITE)
            null -> page
            else -> proof
        } }
        assertTrue(repo.fetchMessages("b", "tool", "c", "new"))
        assertEquals(listOf(8L, null, 9L), requests.map { it.after_seq })
        requests.clear()
        reply = { page.copy(messages = listOf(row(5), row(6)), latest_seq = 6, has_more = false) }
        repo.fetchMessages("b", "tool", "c", "new")
        assertEquals(1, requests.size)
        assertEquals(6L, dao.maxSeq("b", "c"))
    }

    @Test fun anonymousPageRequiresExactRewriteAndNextCheckUsesTail() = runBlocking {
        val anonymous = page.copy(messages = page.messages.map { it.copy(id = "") })
        repo.saveIncomingMessages("b", "c", "old", anonymous.messages + row(9))
        val rewrite = anonymous.copy(reset_reason = ResetReason.RESET_REASON_HISTORY_REWRITE)
        reply = { if (it.after_seq == null) anonymous else rewrite.copy(messages = page.messages) }
        kotlin.test.assertFailsWith<IllegalStateException> { reset() }
        assertEquals(9L, dao.maxSeq("b", "c"))
        reply = { if (it.after_seq == null) anonymous else rewrite }
        assertTrue(reset())
        assertEquals(9L, requests.last().anchor?.seq)
        assertEquals(5L, dao.maxSeq("b", "c"))
        assertFalse(repo.fetchMessages("b", "tool", "c", "new"))
        assertEquals(0L, requests.last().before_seq)
    }

    @Test fun rollbackPastWindowStartRecomputesBoundWithoutLoadingAllHistory() = runBlocking {
        repo.saveIncomingMessages("b", "c", "old", (1L..700L).map(::row))
        val window = TranscriptWindow(dao, "b", "c")
        val pages = withTimeout(10_000L) {
            window.observe().onEach {
                if (it.last().seq == 700L) dao.deleteMessagesAfterSeq("b", "c", 320)
            }.take(2).toList()
        }
        assertEquals(listOf(700L, 320L), pages.map { it.last().seq })
        assertEquals(listOf(200, 200), pages.map { it.size })
    }
}
