package com.venomai.free.whatsapp

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class WhatsAppAutomationController(context: Context) {

    private val store = WhatsAppBridgeConfigStore(context)
    private val client = WhatsAppBridgeClient()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(WhatsAppAutomationUiState(config = store.load()))
    val state: StateFlow<WhatsAppAutomationUiState> = _state.asStateFlow()

    private var pairingPollJob: Job? = null

    init {
        if (_state.value.config.isConfigured()) {
            refreshAll()
        }
    }

    fun saveBridgeConfig(baseUrl: String, authToken: String) {
        val updated = _state.value.config.copy(
            bridgeBaseUrl = baseUrl.trim().trimEnd('/'),
            bridgeAuthToken = authToken.trim()
        )
        store.save(updated)
        _state.update {
            it.copy(
                config = updated,
                errorMessage = null,
                statusBanner = "Bridge settings saved. Testing connection..."
            )
        }
        refreshAll()
    }

    fun toggleGlobalMaster(enabled: Boolean) {
        val updated = _state.value.config.copy(masterEnabled = enabled)
        store.save(updated)
        _state.update {
            it.copy(
                config = updated,
                statusBanner = if (enabled) "WhatsApp Automation enabled." else "WhatsApp Automation paused globally on this device."
            )
        }
        // Propagate master toggle to all connected accounts on bridge
        if (updated.isConfigured()) {
            scope.launch {
                _state.value.accounts.forEach { acc ->
                    if (acc.status != "LOGGED_OUT") {
                        client.setAccountPaused(updated.bridgeBaseUrl, updated.bridgeAuthToken, acc.accountId, !enabled)
                    }
                }
                refreshAccounts()
            }
        }
    }

    fun refreshAll() {
        val cfg = _state.value.config
        if (!cfg.isConfigured()) {
            _state.update { it.copy(errorMessage = "Enter your Render Bridge URL and Bridge Auth Token first.") }
            return
        }
        scope.launch {
            _state.update { it.copy(isTestingBridge = true, errorMessage = null) }
            client.checkHealth(cfg.bridgeBaseUrl).fold(
                onSuccess = { health ->
                    _state.update {
                        it.copy(
                            bridgeHealth = health,
                            isTestingBridge = false,
                            statusBanner = if (health.dbConnected) {
                                "Bridge Online (${health.activeSessions} active sessions)"
                            } else {
                                "Bridge reachable, waiting for MongoDB Atlas connection."
                            }
                        )
                    }
                    refreshAccounts()
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            bridgeHealth = WhatsAppBridgeHealth(ok = false, status = "offline", error = err.message),
                            isTestingBridge = false,
                            errorMessage = "Bridge unreachable: ${err.message}"
                        )
                    }
                }
            )
        }
    }

    fun refreshAccounts() {
        val cfg = _state.value.config
        if (!cfg.isConfigured()) return
        scope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            client.fetchAccounts(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, cfg.userId).fold(
                onSuccess = { resp ->
                    val currentSelected = _state.value.selectedLogAccountId
                    val nextSelected = if (resp.accounts.any { it.accountId == currentSelected }) {
                        currentSelected
                    } else {
                        resp.accounts.firstOrNull()?.accountId.orEmpty()
                    }
                    _state.update {
                        it.copy(
                            isLoading = false,
                            killSwitchActive = resp.killSwitch,
                            accounts = resp.accounts,
                            selectedLogAccountId = nextSelected
                        )
                    }
                    if (nextSelected.isNotBlank()) {
                        refreshLogsAndHealth(nextSelected)
                    }
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "Failed loading accounts: ${err.message}"
                        )
                    }
                }
            )
        }
    }

    fun requestPairingCode(label: String, phoneNumber: String, planTier: String) {
        val cfg = _state.value.config
        if (!cfg.isConfigured()) {
            _state.update { it.copy(errorMessage = "Configure Render Bridge URL and Auth Token first.") }
            return
        }
        scope.launch {
            _state.update { it.copy(isPairingRequesting = true, errorMessage = null, statusBanner = null) }
            client.requestPairingCode(
                baseUrl = cfg.bridgeBaseUrl,
                token = cfg.bridgeAuthToken,
                userId = cfg.userId,
                label = label,
                phoneNumber = phoneNumber,
                plan = planTier
            ).fold(
                onSuccess = { session ->
                    _state.update {
                        it.copy(
                            isPairingRequesting = false,
                            activePairing = session,
                            statusBanner = "8-digit code generated. Enter it in WhatsApp -> Linked Devices."
                        )
                    }
                    startPairingPoller(session.accountId)
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            isPairingRequesting = false,
                            errorMessage = "Pairing failed: ${err.message}"
                        )
                    }
                }
            )
        }
    }

    private fun startPairingPoller(accountId: String) {
        pairingPollJob?.cancel()
        pairingPollJob = scope.launch {
            val cfg = _state.value.config
            repeat(40) { // Poll up to ~2 minutes (every 3s)
                if (!isActive) return@launch
                delay(3000L)
                val res = client.fetchAccountStatus(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId)
                val status = res.getOrNull()?.account?.status
                if (status == "ONLINE") {
                    _state.update {
                        it.copy(
                            activePairing = null,
                            statusBanner = "WhatsApp account connected and ONLINE."
                        )
                    }
                    refreshAccounts()
                    return@launch
                } else if (status == "LOGGED_OUT" || status == "ERROR") {
                    _state.update {
                        it.copy(
                            activePairing = it.activePairing?.copy(status = status, isPolling = false),
                            errorMessage = res.getOrNull()?.account?.lastError ?: "Pairing stopped ($status)."
                        )
                    }
                    return@launch
                }
            }
            _state.update {
                it.copy(activePairing = it.activePairing?.copy(isPolling = false))
            }
        }
    }

    fun dismissPairingCard() {
        pairingPollJob?.cancel()
        _state.update { it.copy(activePairing = null) }
        refreshAccounts()
    }

    fun toggleAccountMaster(accountId: String, enabled: Boolean) {
        val cfg = _state.value.config
        if (!cfg.isConfigured()) return
        scope.launch {
            client.updateAccountMasterToggle(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId, enabled).fold(
                onSuccess = {
                    _state.update { it.copy(statusBanner = if (enabled) "Account automation ON." else "Account automation OFF.") }
                    refreshAccounts()
                },
                onFailure = { err ->
                    _state.update { it.copy(errorMessage = err.message) }
                }
            )
        }
    }

    fun setAccountPaused(accountId: String, pause: Boolean) {
        val cfg = _state.value.config
        if (!cfg.isConfigured()) return
        scope.launch {
            client.setAccountPaused(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId, pause).fold(
                onSuccess = {
                    _state.update { it.copy(statusBanner = if (pause) "Account paused." else "Account resumed.") }
                    refreshAccounts()
                },
                onFailure = { err ->
                    _state.update { it.copy(errorMessage = err.message) }
                }
            )
        }
    }

    fun logoutAccount(accountId: String) {
        val cfg = _state.value.config
        if (!cfg.isConfigured()) return
        scope.launch {
            client.logoutAccount(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId).fold(
                onSuccess = {
                    _state.update { it.copy(statusBanner = "WhatsApp session logged out cleanly.") }
                    refreshAccounts()
                },
                onFailure = { err ->
                    _state.update { it.copy(errorMessage = err.message) }
                }
            )
        }
    }

    fun selectAccountForLogs(accountId: String) {
        _state.update { it.copy(selectedLogAccountId = accountId) }
        refreshLogsAndHealth(accountId)
    }

    fun refreshLogsAndHealth(accountId: String = _state.value.selectedLogAccountId) {
        val cfg = _state.value.config
        if (!cfg.isConfigured() || accountId.isBlank()) return
        scope.launch {
            val statusRes = client.fetchAccountStatus(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId)
            val logsRes = client.fetchLogs(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId)
            _state.update {
                it.copy(
                    selectedAccountHealth = statusRes.getOrNull()?.health ?: it.selectedAccountHealth,
                    logs = logsRes.getOrNull() ?: it.logs
                )
            }
        }
    }

    fun sendTestMessage(accountId: String, toPhone: String, message: String) {
        val cfg = _state.value.config
        if (!cfg.isConfigured()) return
        scope.launch {
            _state.update { it.copy(isSendingTest = true, errorMessage = null) }
            client.sendTestMessage(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId, toPhone, message).fold(
                onSuccess = { jid ->
                    _state.update {
                        it.copy(
                            isSendingTest = false,
                            statusBanner = "Test WhatsApp message sent to $jid."
                        )
                    }
                    refreshLogsAndHealth(accountId)
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            isSendingTest = false,
                            errorMessage = "Send failed: ${err.message}"
                        )
                    }
                }
            )
        }
    }

    fun close() {
        pairingPollJob?.cancel()
        scope.cancel()
    }
}
