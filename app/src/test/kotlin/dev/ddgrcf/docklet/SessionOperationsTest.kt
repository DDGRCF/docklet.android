package dev.ddgrcf.docklet.vm

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.proto.v1.AgentAction
import dev.ddgrcf.docklet.proto.v1.AgentMaintenanceResponse
import dev.ddgrcf.docklet.proto.v1.CompactSessionResponse
import dev.ddgrcf.docklet.proto.v1.SessionConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
@OptIn(ExperimentalCoroutinesApi::class)
class SessionOperationsTest {
    private var target = SessionRoute("bridge", "one", "codex", "a", "a", "/work")
    private val toast = MutableStateFlow<String?>(null)
    private val config = MutableStateFlow<SessionConfigUi?>(null)

    @Test fun refreshStartedBeforeSelectionCannotRestoreOldModel() = runTest {
        val pending = CompletableDeferred<SessionConfig>()
        val accepted = mutableListOf<String>()
        val controller = SessionConfigController(
            scope = this, route = { target }, config = config, closed = MutableStateFlow(false),
            load = { _, _ -> pending.await() },
            write = { _, sid, model, _, _ -> SessionConfig(session_id = sid, model = model) },
            awaitResume = { target.session }, applyConfig = { accepted.add(it.model) },
            checkMissing = { _, _ -> }, toast = toast,
        )
        controller.refresh(false)
        runCurrent()
        assertTrue(controller.sessionConfigRefreshing.value)
        controller.changeSelection(model = "new")
        runCurrent()
        pending.complete(SessionConfig(session_id = "one", model = "old"))
        advanceUntilIdle()
        assertEquals(listOf("new"), accepted)
        assertFalse(controller.sessionConfigRefreshing.value)
        assertFalse(controller.selecting)
    }

    @Test fun changingConversationDuringInstallSkipsRestart() = runTest {
        val installed = CompletableDeferred<AgentMaintenanceResponse>()
        val actions = mutableListOf<AgentAction>()
        val switching = MutableStateFlow<String?>(null)
        var restarted = false
        val controller = AgentMaintenanceController(
            scope = this, route = { target },
            maintain = { _, _, _, action, _ -> actions.add(action); installed.await() },
            switching = switching, toast = toast, restarted = { restarted = true },
        )
        controller.restart("v2")
        runCurrent()
        assertEquals("restart", switching.value)
        target = target.copy(activeConversation = "b")
        installed.complete(AgentMaintenanceResponse(installed_version = "v2"))
        advanceUntilIdle()
        assertEquals(listOf(AgentAction.AGENT_ACTION_INSTALL), actions)
        assertFalse(restarted)
        assertNull(switching.value)
        assertEquals(AgentMaintenanceUi(), controller.maintenance.value)
        assertNull(toast.value)
    }

    @Test fun manualCompactionOnlyAcceptsTheExactCommand() {
        assertEquals("", compactInstructions(" /Compact "))
        assertEquals("保留状态", compactInstructions("/COMPACT\n 保留状态 "))
        assertNull(compactInstructions("/compaction 说明"))
        assertNull(compactInstructions("文档中的 /compact"))
    }

    @Test fun compactRequiresCurrentCapabilityBeforeAndAfterAwaitingResume() = runTest {
        val ready = CompletableDeferred<String>()
        var calls = 0
        val controller = CompactionController(
            scope = backgroundScope, route = { target }, config = config,
            messages = MutableStateFlow(emptyList()), decode = { emptyList() }, awaitResume = { ready.await() },
            request = { _, _, _ -> calls++; CompactSessionResponse(started = true) }, toast = toast,
        )
        val enabled = SessionConfigUi(sessionId = target.session, supportsCompact = true)
        for (initial in listOf(null, enabled.copy(supportsCompact = false), enabled.copy(sessionId = "other"))) {
            config.value = initial
            controller.compact("")
            runCurrent()
            assertFalse(controller.suppressPlaceholder)
            assertEquals(tr(R.string.docklet_compact_unavailable), toast.value)
        }
        config.value = enabled
        controller.compact("")
        runCurrent()
        assertTrue(controller.suppressPlaceholder)
        config.value = enabled.copy(supportsCompact = false)
        ready.complete(target.session)
        runCurrent()
        assertFalse(controller.suppressPlaceholder)
        assertEquals(0, calls)
    }

    @Test fun forwardingANativeCommandDoesNotWaitForCompletionOrClaimSuccess() = runTest {
        val calls = mutableListOf<String>()
        val forwarded = CompletableDeferred<CompactSessionResponse>()
        val controller = CompactionController(
            scope = backgroundScope, route = { target }, config = config,
            messages = MutableStateFlow(emptyList()), decode = { emptyList() }, awaitResume = { target.session },
            request = { _, _, focus ->
                calls += focus
                forwarded.await()
            }, toast = toast,
        )
        config.value = SessionConfigUi(sessionId = target.session, supportsCompact = true, compactViaCommand = true)
        controller.compact(" 保留任务 ")
        controller.compact("重复点击")
        runCurrent()
        controller.shouldRefreshTail(true)
        controller.shouldRefreshTail(false)
        forwarded.complete(CompactSessionResponse(started = true, status = "compact_forwarded"))
        runCurrent()
        assertEquals(listOf("保留任务"), calls)
        assertEquals(tr(R.string.docklet_compact_forwarded), toast.value)
        assertFalse(controller.isCompacting.value)
        assertFalse(controller.suppressPlaceholder)
        assertNull(config.value?.compaction)
    }

    @Test fun compactNeverFollowsAReboundConversation() = runTest {
        val ready = CompletableDeferred<String>()
        var calls = 0
        val controller = CompactionController(
            scope = backgroundScope, route = { target }, config = config,
            messages = MutableStateFlow(emptyList()), decode = { emptyList() }, awaitResume = { ready.await() },
            request = { _, _, _ -> calls++; CompactSessionResponse(started = true) }, toast = toast,
        )
        config.value = SessionConfigUi(sessionId = target.session, supportsCompact = true)
        controller.compact("")
        runCurrent()
        target = target.copy(activeConversation = "b")
        ready.complete(target.session)
        runCurrent()
        assertEquals(0, calls)
        assertFalse(controller.suppressPlaceholder)
        assertNull(toast.value)
    }

    @Test fun compactionEventsTakePrecedenceOverLateReceiptUntilIdle() = runTest {
        val receipt = CompletableDeferred<CompactSessionResponse>()
        config.value = SessionConfigUi(sessionId = target.session, supportsCompact = true)
        val controller = CompactionController(
            scope = backgroundScope, route = { target }, config = config,
            messages = MutableStateFlow(emptyList()), decode = { emptyList() },
            awaitResume = { target.session },
            request = { _, _, _ -> receipt.await() }, toast = toast, now = { testScheduler.currentTime },
        )
        controller.compact("")
        runCurrent()
        assertFalse(controller.shouldRefreshTail(false))
        assertTrue(controller.startFromEvent(1L, "a", "id"))
        receipt.complete(CompactSessionResponse(started = false))
        runCurrent()
        assertTrue(controller.suppressPlaceholder)
        assertNull(toast.value)
        config.value = SessionConfigUi(isRunning = true)
        controller.finishFromEvent()
        assertTrue(controller.suppressPlaceholder)
        config.value = SessionConfigUi(isRunning = false)
        controller.shouldRefreshTail(false)
        assertFalse(controller.suppressPlaceholder)
    }
}
