package dev.ddgrcf.sidekick.vm

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.ddgrcf.sidekick.core.relay.QrPairingPayload
import dev.ddgrcf.sidekick.core.relay.ApproveEnrollResponse
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import dev.ddgrcf.sidekick.core.relay.RelayApi
import dev.ddgrcf.sidekick.core.relay.RelayDevice
import dev.ddgrcf.sidekick.core.relay.RelaySocketManager
import dev.ddgrcf.sidekick.core.relay.TokenManager
import dev.ddgrcf.sidekick.core.store.SecretStore
import dev.ddgrcf.sidekick.service.PushDistributorInfo
import dev.ddgrcf.sidekick.service.UnifiedPushManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject

@HiltViewModel
class PairViewModel @Inject constructor(
    private val api: RelayApi,
    private val tokenManager: TokenManager,
    private val secretStore: SecretStore,
    private val socketManager: RelaySocketManager,
) : ViewModel() {
    private val json = Json { ignoreUnknownKeys = true }

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    private val _isError = MutableStateFlow(false)
    val isError: StateFlow<Boolean> = _isError.asStateFlow()

    private val _pairedSuccess = MutableStateFlow(false)
    val pairedSuccess: StateFlow<Boolean> = _pairedSuccess.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun consumePairedSuccess() {
        _pairedSuccess.value = false
    }

    data class LoginPrompt(val name: String, val code: String, val fingerprint: String, val firstLogin: Boolean)
    private val _loginPrompt = MutableStateFlow<LoginPrompt?>(null)
    val loginPrompt = _loginPrompt.asStateFlow()
    private var pending: QrPairingPayload? = null

    fun cancelLogin() {
        pending = null
        _loginPrompt.value = null
    }

    fun confirmLogin() {
        val qr = pending ?: return
        cancelLogin()
        approveAndHandshake(qr)
    }

    fun pairWithQrJson(rawJson: String) {
        if (_busy.value || pending != null || _pairedSuccess.value) return
        _busy.value = true
        _status.value = null
        _isError.value = false
        viewModelScope.launch {
            try {
                val qr = if (rawJson.length <= 2048) runCatching { json.decodeFromString<QrPairingPayload>(rawJson) }.getOrNull() else null
                val base = secretStore.current().relayUrl
                if (qr == null || !qr.validFor(base)) {
                    _isError.value = true
                    _status.value = if (qr != null && RelayApi.normalizeHttp(qr.relay) != RelayApi.normalizeHttp(base))
                        tr(R.string.pair_wrong_relay) else tr(R.string.docklet_invalid_pairing_qr_code)
                    return@launch
                }
                pending = qr
                _loginPrompt.value = LoginPrompt(qr.name, qr.eid.take(8), SecretStore.fingerprintFromBase64(qr.pk), qr.action == "login")
            } catch (e: java.io.IOException) {
                _isError.value = true
                _status.value = tr(R.string.docklet_pairing_failed)
            } finally {
                _busy.value = false
            }
        }
    }

    private suspend fun registerWorkstation(qr: QrPairingPayload): ApproveEnrollResponse {
        tokenManager.withValidToken { url, tok -> api.approveWorkstation(url, tok, qr) }
        _status.value = tr(R.string.pair_wait_online)
        val device = withTimeoutOrNull(60_000L) {
            var found: RelayDevice? = null
            while (found == null) {
                delay(1500)
                found = tokenManager.withValidToken { url, tok ->
                    check(qr.validFor(url))
                    api.listDevices(url, tok).singleOrNull { it.kind == "bridge" && it.online && it.pubkey == qr.pk }
                }
            }
            found
        } ?: error(tr(R.string.pair_online_timeout))
        return ApproveEnrollResponse(ok = true, bridge_device_id = device.id, bridge_name = device.name, bridge_pubkey = device.pubkey)
    }

    private fun approveAndHandshake(qr: QrPairingPayload) {
        if (_busy.value || pending != null) return
        _busy.value = true
        viewModelScope.launch {
            _isError.value = false
            _status.value = tr(R.string.docklet_pairing)
            runCatching {
                var deviceId = secretStore.current().deviceId
                if (deviceId.isBlank()) {
                    val kp = secretStore.ensureNoiseKeyPair()
                    val pubB64 = java.util.Base64.getEncoder().encodeToString(kp.publicKey)
                    val reg = tokenManager.withValidToken { url, tok ->
                        api.registerDevice(url, tok, "${Build.MANUFACTURER} ${Build.MODEL}".trim(), pubB64)
                    }
                    secretStore.updateTokens(reg.access_token, reg.expires_at_ms, reg.refresh_token, deviceId = reg.device_id)
                    deviceId = reg.device_id
                }
                val approved = if (qr.action == "login") registerWorkstation(qr) else tokenManager.withValidToken { url, tok ->
                    check(qr.validFor(url)) { tr(R.string.pair_wrong_relay) }
                    api.approveEnroll(url, tok, qr.eid, deviceId)
                }
                check(approved.ok && approved.bridge_device_id.isNotBlank() &&
                    qr.pk == approved.bridge_pubkey) { tr(R.string.docklet_pairing_failed) }
                socketManager.pairWithBridge(
                    bridgeId = approved.bridge_device_id,
                    pskB64 = qr.psk,
                    expectedBridgePubB64 = qr.pk,
                )
                if (approved.bridge_name.isNotBlank()) {
                    secretStore.cacheBridgeNames(mapOf(approved.bridge_device_id to approved.bridge_name))
                }
                _isError.value = false
                _status.value = tr(R.string.docklet_successfully_paired, approved.bridge_name)
                _pairedSuccess.value = true
            }.onFailure { e ->
                _busy.value = false
                if (e is kotlinx.coroutines.CancellationException) throw e
                _isError.value = true
                _status.value = when {
                    e is dev.ddgrcf.sidekick.core.relay.RelayHttpException && e.statusCode in setOf(404, 409, 410) -> tr(R.string.pair_expired)
                    e.message == tr(R.string.pair_online_timeout) -> tr(R.string.pair_online_timeout)
                    else -> tr(R.string.docklet_pairing_failed)
                }
            }
            _busy.value = false
        }
    }
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val downloads: dev.ddgrcf.sidekick.ui.Downloads,
    private val api: RelayApi,
    private val tokenManager: TokenManager,
    private val secretStore: SecretStore,
    private val socketManager: RelaySocketManager,
    private val coordinator: dev.ddgrcf.sidekick.data.SessionSubscriptionCoordinator,
    private val pushManager: UnifiedPushManager,
) : ViewModel() {
    val prefs = secretStore.prefs.stateIn(viewModelScope, SharingStarted.Eagerly, dev.ddgrcf.sidekick.core.store.SecretPrefs())

    fun pendingSavePaths(): Set<String> = downloads.rows.value.asSequence()
        .filter { it.record.uri.isEmpty() && it.record.cache.isNotBlank() }
        .map { it.record.cache }.toSet()


    private val _pushDistributors = MutableStateFlow<List<PushDistributorInfo>>(emptyList())
    val pushDistributors: StateFlow<List<PushDistributorInfo>> = _pushDistributors.asStateFlow()

    private val _pushBusy = MutableStateFlow(false)
    val pushBusy: StateFlow<Boolean> = _pushBusy.asStateFlow()

    private val _devices = MutableStateFlow<List<RelayDevice>>(emptyList())
    val devices: StateFlow<List<RelayDevice>> = _devices.asStateFlow()

    private val _otpauthUri = MutableStateFlow<String?>(null)
    val otpauthUri: StateFlow<String?> = _otpauthUri.asStateFlow()

    private val _recoveryCodes = MutableStateFlow<List<String>>(emptyList())
    val recoveryCodes: StateFlow<List<String>> = _recoveryCodes.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        refreshDevices()
        refreshPushDistributors()
    }

    fun refreshPushDistributors() {
        _pushDistributors.value = runCatching { pushManager.listInstalledDistributors() }.getOrDefault(emptyList())
    }

    fun enableUnifiedPush(distributorPackage: String) {
        viewModelScope.launch {
            _pushBusy.value = true
            runCatching {
                pushManager.registerUnifiedPush(distributorPackage)
                _message.value = tr(R.string.docklet_registration_requested_from_distributor_waiting_for)
            }.onFailure { _message.value = it.message ?: tr(R.string.docklet_unifiedpush_registration_failed) }
            _pushBusy.value = false
        }
    }

    fun saveDirectNtfyUrl(rawUrl: String) {
        viewModelScope.launch {
            _pushBusy.value = true
            runCatching {
                pushManager.saveDirectNtfyEndpoint(rawUrl)
                _message.value = tr(R.string.docklet_ntfy_offline_push_address_saved)
            }.onFailure { _message.value = it.message ?: tr(R.string.docklet_failed_to_save_push_address) }
            _pushBusy.value = false
        }
    }

    fun disableOfflinePush() {
        viewModelScope.launch {
            _pushBusy.value = true
            runCatching {
                pushManager.disablePush()
                _message.value = tr(R.string.docklet_background_offline_push_disabled)
            }.onFailure { _message.value = it.message ?: tr(R.string.docklet_failed_to_disable_push) }
            _pushBusy.value = false
        }
    }

    fun sendTestPush() {
        viewModelScope.launch {
            _pushBusy.value = true
            runCatching {
                pushManager.sendTestPush()
                _message.value = tr(R.string.docklet_requested_a_test_push_from_relay)
            }.onFailure { _message.value = it.message ?: tr(R.string.docklet_failed_to_send_test_push) }
            _pushBusy.value = false
        }
    }

    fun refreshDevices() {
        viewModelScope.launch {
            runCatching {
                val devs = tokenManager.withValidToken { url, tok -> api.listDevices(url, tok) }
                _devices.value = devs
                secretStore.cacheBridgeNames(
                    devs.filter { it.kind == "bridge" && it.name.isNotBlank() }.associate { it.id to it.name },
                )
            }
        }
    }

    fun enrollTotp() {
        viewModelScope.launch {
            runCatching {
                val res = tokenManager.withValidToken { url, tok -> api.enrollTotp(url, tok) }
                _otpauthUri.value = res.otpauth_uri
            }.onFailure { _message.value = it.message }
        }
    }

    fun confirmTotp(code: String) {
        viewModelScope.launch {
            runCatching {
                val res = tokenManager.withValidToken { url, tok -> api.confirmTotp(url, tok, code.trim()) }
                _otpauthUri.value = null
                _recoveryCodes.value = res.recovery_codes
            }.onFailure { _message.value = it.message ?: tr(R.string.docklet_totp_verification_failed) }
        }
    }

    fun dismissRecoveryCodes() {
        _recoveryCodes.value = emptyList()
    }

    fun setTerminalFont(id: String) {
        viewModelScope.launch { secretStore.updateTerminalFont(id = id) }
    }

    fun setTerminalFontSize(size: Float) {
        viewModelScope.launch { secretStore.updateTerminalFont(fontSize = size) }
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch {
            secretStore.updateThemeMode(mode)
        }
    }

    fun updateNotificationPrefs(
        notifyTurnCompleted: Boolean? = null,
        notifyApprovals: Boolean? = null,
        notifyErrors: Boolean? = null,
        notifyLiveStatus: Boolean? = null,
        notifyPreview: Boolean? = null,
        notifyTurnSilent: Boolean? = null,
        notifyMinTurnSeconds: Int? = null,
    ) {
        viewModelScope.launch {
            secretStore.updateNotificationPrefs(
                notifyTurnCompleted = notifyTurnCompleted,
                notifyApprovals = notifyApprovals,
                notifyErrors = notifyErrors,
                notifyLiveStatus = notifyLiveStatus,
                notifyPreview = notifyPreview,
                notifyTurnSilent = notifyTurnSilent,
                notifyMinTurnSeconds = notifyMinTurnSeconds,
            )
        }
    }

    fun revokeDevice(deviceId: String) {
        viewModelScope.launch {
            runCatching {
                tokenManager.withValidToken { url, tok -> api.revokeDevice(url, tok, deviceId) }
                secretStore.removePeerPin(deviceId)
                socketManager.removeBridge(deviceId)
                coordinator.clearBridge(deviceId)
                refreshDevices()
            }.onFailure { _message.value = it.message }
        }
    }

    fun logout(onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching { pushManager.disablePush() }
            val cur = secretStore.current()
            api.logout(cur.relayUrl, cur.refreshToken)
            downloads.clearAccount()
            dev.ddgrcf.sidekick.util.ChatTrace.clear()
            coordinator.clearAll()
            socketManager.stop()
            secretStore.clearAuth()
            onDone()
        }
    }
}
