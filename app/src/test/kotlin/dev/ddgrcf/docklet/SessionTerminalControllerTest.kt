package dev.ddgrcf.docklet.vm

import dev.ddgrcf.docklet.proto.v1.PtyOutput
import dev.ddgrcf.docklet.proto.v1.Screen
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SessionTerminalControllerTest {
    private var route = SessionRoute("bridge", "one", "codex", "a", "a", "/work")

    @Test fun replayKeepsOnlyCurrentSnapshotAndNewSessionStartsEmpty() = runTest {
        val terminal = SessionTerminalController(this, { route }, { _, _ -> }, { _, _, _, _ -> })
        terminal.output(PtyOutput(data_ = "old".encodeUtf8(), cols = 90, rows = 40))
        terminal.output(PtyOutput(data_ = "new".encodeUtf8(), reset = true))
        assertEquals("new", terminal.ptyOutputEvents.replayCache.single().data.decodeToString())
        assertEquals(90, terminal.nativeTerminal.value.remoteCols)
        terminal.screen(Screen(revision = 55, ansi = "previous".encodeUtf8()))
        terminal.toggleForceFit()
        terminal.resetPty()
        assertTrue(terminal.ptyOutputEvents.replayCache.isEmpty())
        assertTrue(terminal.nativeTerminal.value.forceFitPhone)
        assertEquals(55L, terminal.screenRevision.value)
        terminal.resetSession()
        assertFalse(terminal.nativeTerminal.value.forceFitPhone)
        assertEquals(0L, terminal.screenRevision.value)
        assertTrue(terminal.screenLines.value.isEmpty())
    }

    @Test fun resizingDeduplicatesUntilDisconnectAndQueuedInputKeepsOriginalDestination() = runTest {
        val sent = mutableListOf<String>()
        val terminal = SessionTerminalController(
            this, { route },
            write = { target, _ -> sent.add("input:${target.session}") },
            resize = { target, _, _, _ -> sent.add("size:${target.session}") },
        )
        terminal.send(byteArrayOf(65))
        terminal.resizePty(80, 25, false)
        terminal.resizePty(80, 25, false)
        terminal.disconnected()
        terminal.resizePty(80, 25, false)
        route = route.copy(session = "two")
        runCurrent()
        assertEquals(listOf("input:one", "size:one", "size:one"), sent)
        terminal.resetSession()
        terminal.resizePty(80, 25, false)
        route = route.copy(session = "_resume_pending")
        terminal.send(byteArrayOf(65))
        runCurrent()
        assertEquals("size:two", sent.last())
    }
}
