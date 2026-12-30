package dev.ddgrcf.docklet.vm

import android.content.Context
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.ddgrcf.docklet.core.relay.ConnectionState
import dev.ddgrcf.docklet.core.relay.RelayApi
import dev.ddgrcf.docklet.core.relay.RelayDevice
import dev.ddgrcf.docklet.core.relay.RelayHttpException
import dev.ddgrcf.docklet.core.relay.RelaySocketManager
import dev.ddgrcf.docklet.core.relay.TokenManager
import dev.ddgrcf.docklet.core.store.SecretStore
import dev.ddgrcf.docklet.core.store.DockletDatabase
import dev.ddgrcf.docklet.data.metadata.MetadataSync
import dev.ddgrcf.docklet.data.projects.PreferenceProjectRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val api: RelayApi,
    private val tokenManager: TokenManager,
    private val socketManager: RelaySocketManager,
    private val secretStore: SecretStore,
    private val db: DockletDatabase,
    private val coordinator: dev.ddgrcf.docklet.data.SessionSubscriptionCoordinator,
) : ViewModel() {
    val connectionState: StateFlow<ConnectionState> = socketManager.connectionState

    val pairedBridgeIds: StateFlow<Set<String>> = secretStore.prefs
        .map { it.peerPins.keys }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val _bridges = MutableStateFlow<List<RelayDevice>>(emptyList())
    val bridges: StateFlow<List<RelayDevice>> = _bridges.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _pullRefreshing = MutableStateFlow(false)
    val pullRefreshing: StateFlow<Boolean> = _pullRefreshing.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    @Volatile
    private var lastRefreshOkMs: Long = 0L

    init {
        viewModelScope.launch {
            socketManager.bridges.collect { list ->
                if (list.isNotEmpty()) {
                    _bridges.value = list
                    secretStore.cacheBridgeNames(list.associate { it.id to it.name })
                }
            }
        }
        viewModelScope.launch {
            socketManager.pinMismatches.collect { bid ->
                _error.value = tr(R.string.docklet_device_key_has_changed_connection_rejected, bid)
            }
        }
        refresh(userInitiated = false)
    }

    fun refresh(userInitiated: Boolean = false) {
        if (!userInitiated && _bridges.value.isNotEmpty() &&
            (_refreshing.value || System.currentTimeMillis() - lastRefreshOkMs < 1_500L)
        ) {
            return
        }
        viewModelScope.launch {
            _refreshing.value = true
            if (userInitiated) _pullRefreshing.value = true
            _error.value = null
            runCatching {
                val devs = tokenManager.withValidToken { url, tok -> api.listDevices(url, tok) }
                val bridgeDevs = devs.filter { it.kind == "bridge" }
                _bridges.value = bridgeDevs
                secretStore.cacheBridgeNames(bridgeDevs.associate { it.id to it.name })
                lastRefreshOkMs = System.currentTimeMillis()
            }.onFailure { e ->
                _error.value = e.message
            }
            _refreshing.value = false
            _pullRefreshing.value = false
        }
    }

    private suspend fun forgetBridge(bridgeId: String, remove: Boolean) {
        secretStore.removePeerPin(bridgeId)
        MetadataSync.clear(bridgeId, appContext)
        val prefs = appContext.getSharedPreferences("conversation_view", Context.MODE_PRIVATE)
        PreferenceProjectRepository(prefs, bridgeId).clear()
        if (remove) socketManager.removeBridge(bridgeId) else socketManager.disconnectPeer(bridgeId)
        coordinator.clearBridge(bridgeId)
        db.sessionDao().deleteByBridge(bridgeId)
        db.historyDao().deleteByBridge(bridgeId)
        db.messageDao().deleteByBridge(bridgeId)
    }

    fun deleteBridge(dev: RelayDevice) {
        viewModelScope.launch {
            _error.value = null
            runCatching {
                try {
                    tokenManager.withValidToken { url, tok -> api.revokeDevice(url, tok, dev.id) }
                } catch (e: RelayHttpException) {
                    if (e.statusCode != 404) throw e
                }
                forgetBridge(dev.id, remove = true)
                _bridges.value = _bridges.value.filterNot { it.id == dev.id }
            }.onFailure { e ->
                _error.value = e.message ?: tr(R.string.docklet_failed_to_delete_workstation)
            }
        }
    }

    fun unpairBridge(dev: RelayDevice) {
        viewModelScope.launch {
            _error.value = null
            runCatching {
                forgetBridge(dev.id, remove = false)
            }.onFailure { e ->
                _error.value = e.message ?: tr(R.string.docklet_failed_to_unpair)
            }
        }
    }
}
