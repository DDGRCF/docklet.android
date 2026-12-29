package dev.ddgrcf.docklet

import dev.ddgrcf.docklet.data.SessionSubscriptionCoordinator.Applied
import dev.ddgrcf.docklet.data.isTerminalViewChange
import dev.ddgrcf.docklet.data.terminalReturn
import dev.ddgrcf.docklet.data.matchesTerminalHandoff
import dev.ddgrcf.docklet.proto.v1.Backend
import dev.ddgrcf.docklet.proto.v1.Conversation
import dev.ddgrcf.docklet.proto.v1.Session
import dev.ddgrcf.docklet.proto.v1.Stream
import dev.ddgrcf.docklet.vm.HandoffBlocker
import dev.ddgrcf.docklet.vm.RuntimeRequestKindUi
import dev.ddgrcf.docklet.vm.RuntimeRequestUi
import dev.ddgrcf.docklet.vm.SessionConfigUi
import dev.ddgrcf.docklet.vm.StreamingMessageState
import dev.ddgrcf.docklet.vm.handoffBlocker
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

    @Test fun idleOrMissingStatusAllowsImmediateBridgeCheck() {
        val idle = StreamingMessageState()
        assertNull(handoffBlocker(idle, null, emptyList()))
        assertNull(handoffBlocker(idle.copy(text = "done"), SessionConfigUi(), emptyList()))
    }

    @Test fun silentTurnStillBlocksHandoff() {
        val idle = StreamingMessageState()
        assertEquals(HandoffBlocker.RUNNING, handoffBlocker(idle.copy(active = true), null, emptyList()))
        assertEquals(HandoffBlocker.RUNNING, handoffBlocker(idle, SessionConfigUi(isRunning = true), emptyList()))
    }

    @Test fun onlyUnresolvedBlockingRequestsHoldHandoff() {
        val approval = RuntimeRequestUi("a", RuntimeRequestKindUi.APPROVAL)
        val question = RuntimeRequestUi("q", RuntimeRequestKindUi.USER_INPUT)
        val optional = question.copy(requestId = "later", blocking = false)
        val idle = StreamingMessageState()
        assertEquals(HandoffBlocker.APPROVAL, handoffBlocker(idle.copy(active = true), null, listOf(approval)))
        assertEquals(HandoffBlocker.INPUT, handoffBlocker(idle, null, listOf(optional, question)))
        assertNull(handoffBlocker(idle, null, listOf(optional)))
    }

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

    @Test fun managedTerminalsRequireAnExplicitReturnToTheSameConversation() {
        for (tool in listOf("antigravity", "opencode", "claude", "omp", "devin", "grok")) {
            val handoff = requireNotNull(terminalReturn(tool, "term", "thread", Backend.BACKEND_TMUX))
            assertEquals("terminal_return_v1", handoff.capability)
            assertEquals("term", handoff.sid)
            assertEquals("thread", handoff.conversation)
            val rpc = Session(id = "new", tool = tool, live = true, backend = Backend.BACKEND_RPC,
                conversation = Conversation(id = "thread"))
            assertTrue(handoff.accepts(rpc))
            assertFalse(handoff.accepts(rpc.copy(id = "term")))
            assertFalse(handoff.accepts(rpc.copy(tool = "pi")))
            assertFalse(handoff.accepts(rpc.copy(live = false)))
            assertFalse(handoff.accepts(rpc.copy(backend = Backend.BACKEND_TMUX)))
            assertFalse(handoff.accepts(rpc.copy(conversation = null)))
            assertFalse(handoff.accepts(rpc.copy(conversation = Conversation(id = "other"))))
            assertNull(terminalReturn(tool, "desktop:term", "thread", Backend.BACKEND_TMUX))
            assertNull(terminalReturn(tool, "term", "_pending_term", Backend.BACKEND_TMUX))
            assertNull(terminalReturn(tool, "term", "", Backend.BACKEND_TMUX))
        }
        assertEquals("antigravity", terminalReturn("agy", "term", "id", Backend.BACKEND_TMUX)?.tool)
        assertNull(terminalReturn("codex", "term", "id", Backend.BACKEND_TMUX))
        assertNull(terminalReturn("shell", "term", "id", Backend.BACKEND_TMUX))
        val pi = requireNotNull(terminalReturn("pi", "term", "old", Backend.BACKEND_TMUX))
        assertEquals("", pi.conversation)
        assertEquals("pi_terminal_return_v1", pi.capability)
        assertTrue(pi.accepts(Session(id = "new", tool = "pi", live = true, backend = Backend.BACKEND_RPC,
            conversation = Conversation(id = "current"))))
    }

    @Test fun codexUsesTheReportedTerminalBackendAndKeepsTheConversation() {
        val terminal = Session(id = "new", tool = "codex", live = true, backend = Backend.BACKEND_CONPTY,
            conversation = Conversation(id = "thread"))
        assertTrue(terminal.matchesTerminalHandoff("old", "codex", "thread"))
        assertFalse(terminal.matchesTerminalHandoff("new", "codex", "thread"))
        assertFalse(terminal.matchesTerminalHandoff("old", "codex", "other"))
        assertFalse(terminal.copy(backend = Backend.BACKEND_TMUX).matchesTerminalHandoff("old", "codex", "thread"))
        assertFalse(terminal.copy(live = false).matchesTerminalHandoff("old", "codex", "thread"))
        val offer = requireNotNull(terminalReturn("codex", "new", "thread", terminal.backend))
        assertTrue(offer.accepts(terminal.copy(id = "rpc", backend = Backend.BACKEND_RPC)))
        assertNull(terminalReturn("codex", "new", "thread", null))
        assertNull(terminalReturn("codex", "new", "thread", Backend.BACKEND_RPC))
        assertNull(terminalReturn("codex", "new", "_pending_new", Backend.BACKEND_CONPTY))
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
