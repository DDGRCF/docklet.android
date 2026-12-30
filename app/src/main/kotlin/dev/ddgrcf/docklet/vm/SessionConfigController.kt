package dev.ddgrcf.docklet.vm

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.proto.v1.RuntimeMode
import dev.ddgrcf.docklet.proto.v1.SessionConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** 同时管理主动读取和设置写入。服务端推送会使旧读请求失效。 */
internal class SessionConfigController(
    private val scope: CoroutineScope,
    private val route: () -> SessionRoute,
    private val config: StateFlow<SessionConfigUi?>,
    private val closed: StateFlow<Boolean>,
    private val load: suspend (String, String) -> SessionConfig?,
    private val write: suspend (String, String, String, String, RuntimeMode) -> SessionConfig?,
    private val awaitResume: suspend () -> String?,
    private val applyConfig: (SessionConfig) -> Unit,
    private val checkMissing: suspend (String, Throwable) -> Unit,
    private val toast: MutableStateFlow<String?>,
) {
    private val _sessionConfigRefreshing = MutableStateFlow(false)
    val sessionConfigRefreshing: StateFlow<Boolean> = _sessionConfigRefreshing.asStateFlow()
    private var configRefreshJob: Job? = null
    private var configRefreshGen = 0L
    private var pendingConfigRefreshSignal: CompletableDeferred<Unit>? = null
    private var selectionJob: Job? = null
    private var selectionGeneration = 0L
    private val configReads = SessionConfigReads()
    private var accessJob: Job? = null
    private var accessGeneration = 0L
    private val _changingAccess = MutableStateFlow(false)
    val changingAccess = _changingAccess.asStateFlow()
    val selecting get() = selectionJob?.isActive == true

    fun reset() {
        configRefreshGen++
        selectionGeneration++
        configReads.invalidate()
        configRefreshJob?.cancel()
        pendingConfigRefreshSignal?.cancel()
        pendingConfigRefreshSignal = null
        selectionJob?.cancel()
        accessGeneration++
        accessJob?.cancel()
        _changingAccess.value = false
        _sessionConfigRefreshing.value = false
    }

    fun invalidate() = configReads.invalidate()

    fun onConfigPushed() {
        pendingConfigRefreshSignal?.complete(Unit)
    }

    suspend fun read(bridge: String, target: String) = configReads.read { load(bridge, target) }

    private fun current(bridge: String, session: String): Boolean {
        val active = route()
        return !closed.value && active.bridge == bridge && active.session == session
    }

    fun refresh(userInitiated: Boolean, replacePending: Boolean = false) {
        val owner = route()
        val currentBridgeId = owner.bridge
        val currentSid = owner.session
        if (currentBridgeId.isBlank() || currentSid.isBlank()) return
        if (_sessionConfigRefreshing.value && !replacePending) return
        val gen = ++configRefreshGen
        configRefreshJob?.cancel()
        configRefreshJob = scope.launch {
            _sessionConfigRefreshing.value = true
            val startedMs = System.currentTimeMillis()
            val signal = CompletableDeferred<Unit>()
            pendingConfigRefreshSignal = signal
            try {
                val startedSelection = selectionGeneration
                runCatchingNonCancel { read(currentBridgeId, currentSid) }
                    .onFailure { if (gen == configRefreshGen && current(currentBridgeId, currentSid)) checkMissing(currentSid, it) }
                    .onSuccess { cfg ->
                        if (cfg != null && startedSelection == selectionGeneration &&
                            gen == configRefreshGen && current(currentBridgeId, currentSid)
                        ) {
                            applyConfig(cfg)
                        }
                        // GetSessionConfig triggers async RefreshUsage on the bridge and pushes
                        // updated quota/usage via config_updated shortly after; await briefly so
                        // the refresh indicator stays visible until fresh metrics arrive.
                        val waitMs = if (userInitiated) 1_200L else 800L
                        withTimeoutOrNull(waitMs) { signal.await() }
                        val minSpinMs = if (userInitiated) 450L else 300L
                        val elapsed = System.currentTimeMillis() - startedMs
                        if (elapsed < minSpinMs) {
                            delay(minSpinMs - elapsed)
                        }
                    }
                    .onFailure { err ->
                        if (userInitiated && gen == configRefreshGen && current(currentBridgeId, currentSid)) {
                            toast.value = err.message ?: tr(R.string.docklet_failed_to_refresh_usage_and_quota)
                        }
                    }
            } finally {
                if (pendingConfigRefreshSignal === signal) {
                    pendingConfigRefreshSignal = null
                }
                if (configRefreshGen == gen) {
                    _sessionConfigRefreshing.value = false
                }
            }
        }
    }

    // 模型和思考档位共享同一份原生配置。仅接受当前会话的确认，不用旧快照回滚用量或运行状态。
    fun changeSelection(model: String = "", level: String = "") {
        val owner = route()
        val bid = owner.bridge
        val sid = owner.session
        if (bid.isBlank() || sid.isBlank() || (model.isBlank() && level.isBlank())) return
        if (selectionJob?.isActive == true) {
            toast.value = tr(R.string.docklet_switch_in_progress_try_again_shortly)
            return
        }
        val gen = ++selectionGeneration
        configReads.invalidate()
        selectionJob = scope.launch {
            val target = selectionTarget(sid) { awaitResume() } ?: return@launch
            fun stillCurrent() = selectionGeneration == gen && current(bid, target)
            if (!stillCurrent()) return@launch
            val prior = config.value
            val response = runCatchingNonCancel {
                write(bid, target, model, level, RuntimeMode.RUNTIME_MODE_UNSPECIFIED)
            }
            if (!stillCurrent()) return@launch
            configReads.invalidate()
            val raw = response.getOrNull()
            val confirmed = raw?.toUi()
            if (confirmed == null || !confirmed.confirmsSelection(target, model, level)) {
                val fallback = if (model.isNotBlank()) tr(R.string.docklet_model_switch_not_confirmed) else tr(R.string.docklet_reasoning_effort_switch_not_confirmed)
                toast.value = response.exceptionOrNull()?.let { formatUserFacingError(it, fallback) } ?: fallback
                refresh(userInitiated = false, replacePending = true)
                return@launch
            }
            val latest = config.value
            val accepted = confirmed.afterSelection(prior, latest, owner.tool.usesModelQuota())
            if (accepted != null) {
                applyConfig(raw)
            } else if (latest == null || !latest.confirmsSelection(target, model, level)) {
                // 并发推送可能已经包含更新的用量或运行态，重新读取，不回放旧响应。
                refresh(userInitiated = false, replacePending = true)
            }
        }
    }

    fun changeAccess(mode: RuntimeModeUi) {
        val owner = route()
        val bid = owner.bridge
        val target = owner.session
        val access = ++accessGeneration
        _changingAccess.value = true
        accessJob = scope.launch {
            fun stillCurrent() = access == accessGeneration && current(bid, target)
            try {
                val result = runCatchingNonCancel {
                    write(bid, target, "", "", mode.toProto())
                        ?.takeIf { it.session_id == target }
                }
                if (!stillCurrent()) return@launch
                val confirmed = result.getOrNull()
                if (confirmed != null) applyConfig(confirmed)
                if (confirmed?.toUi()?.runtimeMode != mode) {
                    toast.value = result.exceptionOrNull()?.let { formatUserFacingError(it, tr(R.string.docklet_failed_to_change_permissions)) }
                        ?: tr(R.string.docklet_agent_did_not_confirm_the_selected)
                    val fresh = runCatchingNonCancel { read(bid, target) }.getOrNull()
                    if (stillCurrent() && fresh?.session_id == target) applyConfig(fresh)
                }
            } finally {
                if (access == accessGeneration) _changingAccess.value = false
            }
        }
    }
}
