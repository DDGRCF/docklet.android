package dev.ddgrcf.docklet.vm

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.proto.v1.AgentAction
import dev.ddgrcf.docklet.proto.v1.AgentMaintenanceResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 维护请求只对发起时的工作站、会话和对话生效。重启确认后再由会话层重建订阅。 */
internal class AgentMaintenanceController(
    private val scope: CoroutineScope,
    private val route: () -> SessionRoute,
    private val maintain: suspend (String, String, String, AgentAction, String) -> AgentMaintenanceResponse,
    private val switching: MutableStateFlow<String?>,
    private val toast: MutableStateFlow<String?>,
    private val restarted: (SessionRoute) -> Unit,
) {
    private val _maintenance = MutableStateFlow(AgentMaintenanceUi())
    val maintenance = _maintenance.asStateFlow()
    private var maintenanceJob: Job? = null
    private var generation = 0L

    fun reset() {
        generation++
        maintenanceJob?.cancel()
        switching.compareAndSet("restart", null)
        _maintenance.value = AgentMaintenanceUi()
    }

    private fun current(owner: SessionRoute, operation: Long): Boolean {
        val active = route()
        return generation == operation && active.bridge == owner.bridge && active.session == owner.session &&
            active.activeConversation == owner.activeConversation
    }

    fun checkVersion() {
        val owner = route()
        val cid = owner.activeConversation
        if (maintenanceJob?.isActive == true || cid.isBlank() || cid.startsWith("_pending_")) return
        val operation = ++generation
        maintenanceJob = scope.launch {
            _maintenance.value = _maintenance.value.copy(checking = true, error = "")
            val result = runCatchingNonCancel {
                maintain(owner.bridge, owner.session, cid, AgentAction.AGENT_ACTION_CHECK, "")
            }
            if (!current(owner, operation)) {
                if (generation == operation) _maintenance.value = AgentMaintenanceUi()
                return@launch
            }
            _maintenance.value = result.fold(
                onSuccess = { AgentMaintenanceUi(it.installed_version, it.latest_version, it.update_available) },
                onFailure = { AgentMaintenanceUi(error = formatUserFacingError(it, tr(R.string.docklet_version_check_failed))) },
            )
        }
    }

    fun restart(target: String) {
        val owner = route()
        val session = owner.session
        val bid = owner.bridge
        val cid = owner.activeConversation
        val operation = ++generation
        maintenanceJob?.cancel()
        maintenanceJob = scope.launch {
            switching.value = "restart"
            try {
                if (target.isNotBlank()) {
                    _maintenance.value = _maintenance.value.copy(phase = tr(R.string.docklet_updating_agent), checking = false)
                    val installed = maintain(bid, session, cid, AgentAction.AGENT_ACTION_INSTALL, target)
                    if (!current(owner, operation)) return@launch
                    check(installed.installed_version == target) { tr(R.string.docklet_installed_version_does_not_match) }
                    _maintenance.value = AgentMaintenanceUi(target, target)
                }
                _maintenance.value = _maintenance.value.copy(phase = tr(R.string.docklet_restarting_session), checking = false)
                val reply = maintain(bid, session, cid, AgentAction.AGENT_ACTION_RESTART, "")
                if (!current(owner, operation)) return@launch
                check(reply.session != null) { tr(R.string.docklet_session_not_restored) }
                restarted(owner)
                toast.value = if (target.isEmpty()) tr(R.string.docklet_session_restarted) else tr(R.string.docklet_updated_to_session_restarted, target)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Throwable) {
                if (current(owner, operation)) toast.value = formatUserFacingError(err, tr(R.string.docklet_maintenance_incomplete))
            } finally {
                if (generation == operation) {
                    switching.compareAndSet("restart", null)
                    _maintenance.value = if (current(owner, operation)) {
                        _maintenance.value.copy(phase = "", checking = false)
                    } else AgentMaintenanceUi()
                }
            }
        }
    }
}
