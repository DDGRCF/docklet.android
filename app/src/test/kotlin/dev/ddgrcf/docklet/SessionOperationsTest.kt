package dev.ddgrcf.docklet.vm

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

    @Test fun compactionEventsTakePrecedenceOverLateReceiptUntilIdle() = runTest {
        val receipt = CompletableDeferred<CompactSessionResponse>()
        val controller = CompactionController(
            scope = backgroundScope, route = { target }, config = config,
            messages = MutableStateFlow(emptyList()), decode = { emptyList() },
            awaitResume = { target.session }, isRpcSession = { _, _ -> true },
            request = { _, _, _ -> receipt.await() }, toast = toast, now = { testScheduler.currentTime },
        )
        controller.compact("", true)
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
