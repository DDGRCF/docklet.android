package dev.ddgrcf.docklet.vm.session

import dev.ddgrcf.docklet.core.relay.PeerFrameEvent
import dev.ddgrcf.docklet.proto.v1.Frame
import dev.ddgrcf.docklet.proto.v1.Presence
import dev.ddgrcf.docklet.proto.v1.PresenceSource
import dev.ddgrcf.docklet.proto.v1.PtyOutput
import dev.ddgrcf.docklet.proto.v1.SessionEvent
import dev.ddgrcf.docklet.vm.SessionConfigUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SessionEventStreamTest {
    private val cursor = SubscriptionCursor()
    private var sid = "one"
    private var closed = false
    private var activity = 0
    private val actions = mutableListOf<String>()
    private val stream = SessionEventStream(
        cursor, { sid }, { closed },
        onTyping = { actions.add("typing:$it") },
        onActivity = { activity++ },
        resetEvents = { cursor.reset(); actions.add("reset") },
        startSnapshot = { actions.add("snapshot") },
        resync = { actions.add("sync") },
    )

    private fun event(seq: Long, session: String = "one", bridge: String = "bridge", snapshot: Boolean = false) =
        PeerFrameEvent(bridge, Frame(event = SessionEvent(
            session_id = session, event_seq = seq, pty_output = if (snapshot) PtyOutput(reset = true) else null,
        )))

    @Test fun routesByBridgeAndCurrentSessionWithoutAdvancingForUnrelatedFrames() = runTest {
        val typing = Presence(session_id = "one", source = PresenceSource.PRESENCE_SOURCE_LOCAL, typing = true)
        stream.collect("bridge", flowOf(
            event(8, bridge = "other"), event(9, session = "other"),
            PeerFrameEvent("bridge", Frame(presence = typing)), event(1), event(2), event(2, "two"), event(3, "two"),
        )) {
            actions.add(it.session_id)
            if (sid == "one") sid = "two" else closed = true
        }
        assertEquals(listOf("typing:true", "one", "two"), actions)
        assertEquals(2, activity)
        assertEquals(2L, cursor.sequence)
    }

    @Test fun ordersGapRecoveryAndSnapshotBeforeDispatchAndIgnoresDuplicates() = runTest {
        stream.collect("bridge", flowOf(event(1), event(3), event(3), event(1, snapshot = true), event(2))) {
            actions.add(it.event_seq.toString())
        }
        assertEquals(listOf("1", "sync", "3", "reset", "snapshot", "1", "2"), actions)
    }

    @Test fun resetAlreadyRecoversTheGapAndDuplicateFramesAreIgnored() = runTest {
        val reset = PeerFrameEvent("bridge", Frame(event = SessionEvent(
            session_id = "one", event_seq = 4L, reset = true,
        )))
        stream.collect("bridge", flowOf(event(1), reset, reset, event(5))) {
            actions.add(if (it.reset == true) "tail" else it.event_seq.toString())
        }
        assertEquals(listOf("1", "tail", "5"), actions)
    }

    @Test fun failedFrameDoesNotEndCollectionButCancellationDoes() = runTest {
        var cancelled = false
        try {
            stream.collect("bridge", flowOf(event(1), event(2), event(3), event(4))) {
                if (it.event_seq == 1L) error("bad frame")
                if (it.event_seq == 3L) throw CancellationException()
                actions.add(it.event_seq.toString())
            }
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
        assertEquals(listOf("sync", "2"), actions)
    }

    @Test fun watchdogOnlyProbesSilentRunningSessionsAndNeverOverlapsRefresh() = runTest {
        val streaming = MutableStateFlow(false)
        val config = MutableStateFlow<SessionConfigUi?>(null)
        val refreshing = MutableStateFlow(false)
        val last = MutableStateFlow(0L)
        val probes = mutableListOf<Long>()
        backgroundScope.launch {
            watchRunningSession(streaming, config, refreshing, last, now = { testScheduler.currentTime }) {
                probes.add(testScheduler.currentTime)
            }
        }
        advanceTimeBy(30_000)
        last.value = testScheduler.currentTime
        config.value = SessionConfigUi(isRunning = true)
        advanceTimeBy(20_000)
        refreshing.value = true
        runCurrent()
        assertTrue(probes.isEmpty())
        refreshing.value = false
        advanceTimeBy(6_000)
        config.value = null
        advanceTimeBy(30_000)
        assertEquals(listOf(55_000L), probes)
        streaming.value = true
        advanceTimeBy(26_000)
        assertEquals(listOf(55_000L, 91_000L, 111_000L), probes)
    }
}
