package dev.ddgrcf.docklet.vm

import dev.ddgrcf.docklet.proto.v1.WorkspaceContext
import dev.ddgrcf.docklet.util.ChatTrace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 工程摘要与详细差异共享请求。详细请求可替代摘要，反向则保留正在加载的差异。 */
internal class WorkspaceContextController(
    private val scope: CoroutineScope,
    private val load: suspend (SessionRoute, Boolean) -> WorkspaceContext?,
    private val route: () -> SessionRoute,
    private val onDirectory: (String) -> Unit,
) {
    private val _context = MutableStateFlow<WorkspaceContextUi?>(null)
    val context = _context.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()

    private class Request(val bridge: String, val session: String, val cwd: String, val includeDiff: Boolean)
    private var job: Job? = null
    private var request: Request? = null

    fun reset() {
        request = null
        job?.cancel()
        job = null
        _context.value = null
        _loading.value = false
    }

    fun refresh(includeDiff: Boolean) {
        val current = route()
        val currentBridgeId = current.bridge
        val currentSid = current.session
        val fallbackCwd = current.cwd.ifBlank { _context.value?.cwd.orEmpty() }
        if (currentBridgeId.isBlank() || (currentSid.isBlank() && fallbackCwd.isBlank())) return
        val previous = request
        if (job?.isActive == true && previous?.session == currentSid && previous.bridge == currentBridgeId &&
            previous.cwd == fallbackCwd && (previous.includeDiff || !includeDiff)
        ) return
        val key = Request(currentBridgeId, currentSid, fallbackCwd, includeDiff)
        request = key
        job?.cancel()
        job = scope.launch {
            _loading.value = true
            try {
                val wc = runCatchingNonCancel {
                    load(current.copy(cwd = fallbackCwd), includeDiff)
                }.onFailure {
                    ChatTrace.w("vm.workspace", "workspace unavailable sid=$currentSid type=${it.javaClass.simpleName}")
                }.getOrNull()
                val active = route()
                if (active.bridge != currentBridgeId || active.session != currentSid || request !== key) return@launch
                if (active.cwd.isNotBlank() && active.cwd != fallbackCwd) {
                    refresh(includeDiff)
                    return@launch
                }
                val ui = wc?.toUi() ?: return@launch
                val old = _context.value
                _context.value = if (!includeDiff && old?.cwd == ui.cwd && old.gitBranch == ui.gitBranch &&
                    ui.gitDiff.isBlank() && ui.changedFiles.isNotEmpty()) ui.copy(gitDiff = old.gitDiff) else ui
                if (ui.cwd.isNotBlank()) onDirectory(ui.cwd)
            } finally {
                if (request === key) _loading.value = false
            }
        }
    }
}
