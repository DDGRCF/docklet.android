package dev.ddgrcf.docklet.vm

import dev.ddgrcf.docklet.core.relay.ConnectionState
import dev.ddgrcf.docklet.util.ChatTrace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal class MessageSyncCoordinator(
    private val scope: CoroutineScope,
    private val connectionState: StateFlow<ConnectionState>,
    private val fetch: suspend (SessionRoute, Boolean, Boolean) -> Boolean,
    private val refreshSessions: suspend (String) -> Unit,
    private val route: () -> SessionRoute,
    private val routeId: () -> String,
    private val preview: () -> Boolean,
    private val _syncingHistory: MutableStateFlow<Boolean>,
    private val onReset: () -> Unit,
    private val onResetFailed: () -> Unit,
) {
    private val bridgeId get() = route().bridge
    private val sid get() = route().session
    private val routeSid get() = routeId()
    val busy get() = historyCheck?.isActive == true || gapJob?.isActive == true
    private var historyCheck: Job? = null
    private var gapJob: Job? = null
    private var recoveringReset = false
    private var recoveryOwner: SessionRoute? = null
    private var pending: Recovery? = null
    private enum class Recovery { GAP, RESET }

    private fun SessionRoute.sameChat(other: SessionRoute) =
        bridge == other.bridge && session == other.session && activeConversation == other.activeConversation

    fun cancel() {
        generation++
        historyCheck?.cancel()
        gapJob?.cancel()
        recoveryOwner = null
        recoveringReset = false
        pending = null
        _syncingHistory.value = false
    }

    private var generation = 0L
    // 事件收集器只登记恢复请求。慢尾页不能阻塞后续的草稿、配置和审批。
    fun resyncAfterGap(replaceTail: Boolean = false) {
        val owner = route()
        val cid = owner.activeConversation
        if (owner.bridge.isBlank() || cid.isBlank() || cid.startsWith("_pending_")) return
        if (recoveryOwner?.sameChat(owner) == false) cancel()
        if (replaceTail) {
            recoveringReset = true
            generation++
            historyCheck?.cancel()
            _syncingHistory.value = true
        }
        val request = if (replaceTail) Recovery.RESET else Recovery.GAP
        if (gapJob?.isActive == true && recoveryOwner?.sameChat(owner) == true) {
            // 在途请求发出后可能又有提交。只保留一次后续检查，重置覆盖增量。
            if (pending != Recovery.RESET) pending = request
            return
        }
        gapJob?.cancel()
        recoveryOwner = owner
        pending = request
        gapJob = scope.launch {
            fun current() = recoveryOwner === owner && owner.sameChat(route())
            try {
                while (current()) {
                    val next = pending ?: break
                    pending = null
                    val reset = next == Recovery.RESET
                    for (attempt in 0..2) {
                        if (attempt > 0) delay(400L shl (attempt - 1))
                        if (!current()) return@launch
                        if (pending == Recovery.RESET) break
                        val result = runCatchingNonCancel { fetch(owner, true, reset) }
                        if (!current()) return@launch
                        if (result.isSuccess) {
                            if (result.getOrThrow()) onReset()
                            break
                        }
                        ChatTrace.w("vm.event", "history recovery failed attempt=${attempt + 1}", result.exceptionOrNull()!!)
                        if (attempt == 2 && reset && pending != Recovery.RESET) onResetFailed()
                    }
                }
            } finally {
                if (recoveryOwner === owner) {
                    recoveryOwner = null
                    if (recoveringReset && historyCheck?.isActive != true) _syncingHistory.value = false
                    recoveringReset = false
                }
            }
        }
    }

    // A warm entry only requests rows after the cached cursor. The repository also repairs
    // gaps and unsettled tool rows. Never hold the live subscription behind a retry delay.
    fun checkHistory(cid: String, showProgress: Boolean = true) {
        val target = route()
        if (recoveryOwner?.sameChat(target) == false) cancel()
        if (recoveringReset) return
        historyCheck?.cancel()
        val bid = bridgeId
        val owner = routeSid
        val gen = ++generation
        historyCheck = scope.launch {
            val pending = cid.isBlank() || cid.startsWith("_pending_")
            fun current() = bridgeId == bid && routeSid == owner && generation == gen && route().activeConversation == cid
            if (!pending && showProgress) _syncingHistory.value = true
            try {
                val reset = syncHistoryOnEntry(
                    connectionState, ::current,
                    onFailure = { ChatTrace.w("vm.history", "sync failed conv=$cid", it) },
                ) {
                    if (pending) {
                        // observeSessions binds the real conversation and starts its first fetch.
                        refreshSessions(bid)
                        false
                    } else fetch(target.copy(session = if (preview()) "" else sid), false, false)
                }
                if (reset == true && current()) {
                    onReset()
                }
            } finally {
                if (!pending && current()) {
                    _syncingHistory.value = false
                }
            }
        }
    }

}
