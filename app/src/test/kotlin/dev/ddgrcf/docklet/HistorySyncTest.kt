package dev.ddgrcf.docklet.vm

import dev.ddgrcf.docklet.core.relay.ConnectionState
import dev.ddgrcf.docklet.core.store.MessageEntity
import dev.ddgrcf.docklet.data.historyAnchorChanged
import dev.ddgrcf.docklet.core.relay.PeerFrameEvent
import dev.ddgrcf.docklet.proto.v1.Frame
import dev.ddgrcf.docklet.proto.v1.SessionEvent
import dev.ddgrcf.docklet.proto.v1.StreamingDraft
import dev.ddgrcf.docklet.vm.session.SessionEventStream
import dev.ddgrcf.docklet.vm.session.SubscriptionCursor
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class HistorySyncTest {
    private val chat = SessionRoute("b", "s", "tool", "c", "c", "")

    @Test fun slowResetDoesNotBlockDraftsAndCoalescesLaterResets() = runTest {
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val progress = MutableStateFlow(false)
        val calls = mutableListOf<Boolean>()
        var applied = 0
        val sync = MessageSyncCoordinator(
            this, MutableStateFlow(ConnectionState.CONNECTED),
            fetch = { _, _, reset ->
                calls.add(reset)
                started.complete(Unit)
                gate.await()
                calls.size == 1
            },
            refreshSessions = { fail() }, route = { chat.copy() }, routeId = { "s" },
            preview = { false }, _syncingHistory = progress,
            onReset = { applied++ }, onResetFailed = { fail() },
        )
        val cursor = SubscriptionCursor()
        val stream = SessionEventStream(cursor, { "s" }, { false }, {}, {}, {}, {}, { fail() })
        val reset = SessionEvent(session_id = "s", event_seq = 1, reset = true)
        val draft = SessionEvent(session_id = "s", event_seq = 2, draft = StreamingDraft(
            active = true, turn_id = "history-3", revision = 1, text = "first",
        ))
        val seen = mutableListOf<String>()
        stream.collect("b", flowOf(PeerFrameEvent("b", Frame(event = reset)), PeerFrameEvent("b", Frame(event = draft)))) {
            if (it.reset == true) {
                sync.resyncAfterGap(true)
                started.await()
            }
            it.draft?.let { d ->
                if (cursor.draft(d.turn_id, d.revision, 10010)) seen.add(d.text)
            }
        }
        assertEquals(listOf("first"), seen)
        assertFalse(cursor.draft("9999", 1, 10010))
        assertFalse(cursor.draft("history-3", 1, 10010))
        assertTrue(cursor.draft("history-4", 1, 10012))
        repeat(3) {
            sync.resyncAfterGap(true)
            sync.resyncAfterGap()
            sync.checkHistory("c")
        }
        assertTrue(progress.value)
        assertEquals(listOf(true), calls)
        gate.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(true, true), calls)
        assertEquals(1, applied)
        assertFalse(progress.value)
        assertFalse(sync.busy)
    }

    @Test fun switchingChatsIgnoresLateResetAndRetriesOnlyTheNewChat() = runTest {
        var active = chat
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val progress = MutableStateFlow(false)
        var attempts = 0
        var failures = 0
        val sync = MessageSyncCoordinator(
            this, MutableStateFlow(ConnectionState.CONNECTED),
            fetch = { owner, _, _ ->
                if (owner == chat) {
                    started.complete(Unit)
                    gate.await()
                    true
                } else {
                    attempts++
                    error("offline")
                }
            },
            refreshSessions = { fail() }, route = { active }, routeId = { active.session },
            preview = { false }, _syncingHistory = progress,
            onReset = { fail() }, onResetFailed = { failures++ },
        )
        sync.resyncAfterGap(true)
        started.await()
        active = chat.copy(bridge = "other")
        gate.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertFalse(progress.value)
        sync.resyncAfterGap(true)
        testScheduler.advanceUntilIdle()
        assertEquals(3, attempts)
        assertEquals(1, failures)
        assertFalse(progress.value)
    }

    @Test fun reusedSequenceRejectsTheOldTimelineButAllowsToolUpdates() {
        val cached = MessageEntity("b", "c", 526L, "ROLE_ASSISTANT", "pending", createdMs = 100L, model = null)
        assertTrue(historyAnchorChanged(cached, cached.copy(createdMs = 200L)))
        assertTrue(historyAnchorChanged(cached, cached.copy(role = "ROLE_USER")))
        assertFalse(historyAnchorChanged(cached, cached.copy(partsJson = "completed")))
        assertFalse(historyAnchorChanged(cached, cached.copy(seq = 527L, createdMs = 200L)))
    }

    @Test fun offlineEntryWaitsAndRetries() = runBlocking {
        val state = MutableStateFlow(ConnectionState.OFFLINE)
        val events = mutableListOf<String>()
        val result = async(start = CoroutineStart.UNDISPATCHED) {
            syncHistoryOnEntry(state, { true }, { events += "failed" }, listOf(0L)) {
                events += "fetch"
                if (events.size == 1) error("disconnect")
                false
            }
        }
        assertTrue(events.isEmpty())
        state.value = ConnectionState.CONNECTED
        assertEquals(false, result.await())
        assertEquals(listOf("fetch", "failed", "fetch"), events)
    }

    @Test fun staleEntryNeverRetries() = runBlocking {
        var current = true
        val state = MutableStateFlow(ConnectionState.CONNECTED)
        val result = syncHistoryOnEntry(state, { current }, { fail() }) {
            current = false
            true
        }
        assertNull(result)
    }

    @Test fun sustainedFailureHasBoundedAttempts() = runBlocking {
        var attempts = 0
        val state = MutableStateFlow(ConnectionState.CONNECTED)
        val result = syncHistoryOnEntry(state, { true }, {}, listOf(0L, 0L, 0L)) {
            attempts++
            error("unavailable")
        }
        assertNull(result)
        assertEquals(4, attempts)
    }
    @Test fun initialSequenceIsNotAGap() {
        assertFalse(hasSessionEventGap(0, 57))
        assertFalse(hasSessionEventGap(57, 58))
        assertTrue(hasSessionEventGap(57, 59))
    }

    @Test fun firstContentAndElapsedTimeControlDraftDelay() {
        assertEquals(0L, draftDelayMs(2L, true))
        assertEquals(8L, draftDelayMs(8L, false))
        assertEquals(0L, draftDelayMs(16L, false))
        assertEquals(0L, draftDelayMs(42L, false))
    }
}
