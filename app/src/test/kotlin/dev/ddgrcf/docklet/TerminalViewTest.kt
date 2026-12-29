package dev.ddgrcf.docklet

import dev.ddgrcf.docklet.data.SessionSubscriptionCoordinator.Applied
import dev.ddgrcf.docklet.data.isTerminalViewChange
import dev.ddgrcf.docklet.proto.v1.Backend
import dev.ddgrcf.docklet.proto.v1.Conversation
import dev.ddgrcf.docklet.proto.v1.Session
import dev.ddgrcf.docklet.proto.v1.Stream
import dev.ddgrcf.docklet.vm.matchesTerminalView
import dev.ddgrcf.docklet.vm.SessionViewMode.CHAT
import dev.ddgrcf.docklet.vm.SessionViewMode.TERMINAL
import dev.ddgrcf.docklet.vm.sessionStreams
import dev.ddgrcf.docklet.vm.supportsLiveTerminal
import org.junit.Assert.*
import org.junit.Test

class TerminalViewTest {
    private val chat = listOf(Stream.STREAM_MESSAGES)
    private val terminal = listOf(Stream.STREAM_PTY, Stream.STREAM_MESSAGES)

    @Test fun codexKeepsMessagesWhenEnteringTerminal() {
        assertTrue(supportsLiveTerminal("codex"))
        for (structured in listOf(true, false)) {
            assertEquals(chat, sessionStreams("codex", true, structured, true, CHAT))
            assertEquals(terminal, sessionStreams("codex", true, structured, false, TERMINAL))
        }
    }

    @Test fun processHandoverRemainsRequiredForOtherTools() {
        for (tool in listOf("pi", "omp", "claude", "opencode", "antigravity", "devin", "grok")) {
            assertFalse(tool, supportsLiveTerminal(tool))
            assertEquals(tool, chat, sessionStreams(tool, true, true, false, TERMINAL))
            assertEquals(tool, terminal, sessionStreams(tool, false, true, false, TERMINAL))
        }
        assertEquals(listOf(Stream.STREAM_PTY), sessionStreams("shell", false, false, false, TERMINAL))
    }

    @Test fun onlySameForegroundConversationKeepsTheEventCursor() {
        val current = Applied(chat, "thread", 12)
        assertTrue(isTerminalViewChange(current, terminal, "thread", 12))
        assertTrue(isTerminalViewChange(current.copy(streams = terminal), chat, "thread", 12))
        assertFalse(isTerminalViewChange(null, terminal, "thread", 12))
        assertFalse(isTerminalViewChange(current, terminal, "other", 12))
        assertFalse(isTerminalViewChange(current, terminal, "thread", 13))
        assertFalse(isTerminalViewChange(current, listOf(Stream.STREAM_NOTIFY), "thread", 12))
    }

    @Test fun sharedViewRejectsMismatchedOrClosedSessions() {
        val session = Session(id = "sid", tool = "codex", live = true, backend = Backend.BACKEND_RPC,
            conversation = Conversation(id = "thread"))
        assertTrue(session.matchesTerminalView("sid", "codex", "thread"))
        assertTrue(session.matchesTerminalView("sid", "codex", "_pending_sid"))
        assertFalse(session.matchesTerminalView("different", "codex", "thread"))
        assertFalse(session.matchesTerminalView("sid", "pi", "thread"))
        assertFalse(session.matchesTerminalView("sid", "codex", "wrong"))
        assertFalse(session.copy(live = false).matchesTerminalView("sid", "codex", "thread"))
        assertFalse(session.copy(conversation = null).matchesTerminalView("sid", "codex", "thread"))
    }
}
