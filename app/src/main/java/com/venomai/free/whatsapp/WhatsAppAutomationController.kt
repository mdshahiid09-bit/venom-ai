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
            verifyAndRefresh(_state.value.config.bridgeBaseUrl, _state.value.config.bridgeAuthToken, persistOnSuccess = false)
        }
    }

    /**
     * Strictly validates URL format, real Venom Bridge `/health` + MongoDB status,
     * AND authenticated Bearer token via `/api/accounts` BEFORE saving or marking verified.
     * Fake/dummy URLs or wrong tokens are strictly rejected with real error messages.
     */
    fun saveAndVerifyBridgeConfig(
        baseUrl: String,
        authToken: String,
        onVerified: () -> Unit = {}
    ) {
        val validationError = client.validateBridgeInputs(baseUrl, authToken)
        if (validationError != null) {
            _state.update {
                it.copy(
                    isBridgeVerified = false,
                    isTestingBridge = false,
                    bridgeHealth = WhatsAppBridgeHealth(ok = false, status = "invalid", error = validationError),
                    accounts = emptyList(),
                    logs = emptyList(),
                    selectedAccountHealth = null,
                    statusBanner = null,
                    errorMessage = validationError
                )
            }
            return
        }
        verifyAndRefresh(baseUrl.trim().trimEnd('/'), authToken.trim(), persistOnSuccess = true, onVerified = onVerified)
    }

    fun clearBridgeConfig() {
        pairingPollJob?.cancel()
        val cleared = _state.value.config.copy(
            bridgeBaseUrl = "",
            bridgeAuthToken = "",
            selectedAccountId = ""
        )
        store.save(cleared)
        _state.update {
            WhatsAppAutomationUiState(
                config = cleared,
                statusBanner = "Bridge credentials cleared."
            )
        }
    }

    fun refreshAll() {
        val cfg = _state.value.config
        val validationError = client.validateBridgeInputs(cfg.bridgeBaseUrl, cfg.bridgeAuthToken)
        if (validationError != null) {
            _state.update {
                it.copy(
                    isBridgeVerified = false,
                    accounts = emptyList(),
                    logs = emptyList(),
                    selectedAccountHealth = null,
                    statusBanner = null,
                    errorMessage = validationError
                )
            }
            return
        }
        verifyAndRefresh(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, persistOnSuccess = false)
    }

    private fun verifyAndRefresh(
        baseUrl: String,
        authToken: String,
        persistOnSuccess: Boolean,
        onVerified: () -> Unit = {}
    ) {
        scope.launch {
            _state.update {
                it.copy(
                    isTestingBridge = true,
                    isLoading = true,
                    errorMessage = null,
                    statusBanner = null
                )
            }

            // Step 1: Verify real Venom WhatsApp Bridge /health & MongoDB connection
            val healthResult = client.checkHealth(baseUrl)
            val health = healthResult.getOrElse { err ->
                val msg = err.message ?: "Could not reach WhatsApp Bridge."
                _state.update {
                    it.copy(
                        isTestingBridge = false,
                        isLoading = false,
                        isBridgeVerified = false,
                        bridgeHealth = WhatsAppBridgeHealth(ok = false, status = "offline", error = msg),
                        accounts = emptyList(),
                        logs = emptyList(),
                        selectedAccountHealth = null,
                        statusBanner = null,
                        errorMessage = msg
                    )
                }
                return@launch
            }

            // Step 2: Verify real Bearer Auth Token via authenticated /api/accounts call
            val userId = _state.value.config.userId
            val accountsResult = client.fetchAccounts(baseUrl, authToken, userId)
            val accountsResp = accountsResult.getOrElse { err ->
                val msg = err.message ?: "Bridge authentication failed."
                _state.update {
                    it.copy(
                        isTestingBridge = false,
                        isLoading = false,
                        isBridgeVerified = false,
                        bridgeHealth = health.copy(authVerified = false, error = msg),
                        accounts = emptyList(),
                        logs = emptyList(),
                        selectedAccountHealth = null,
                        statusBanner = null,
                        errorMessage = msg
                    )
                }
                return@launch
            }

            // Both /health (service + MongoDB) AND Bearer Auth Token genuinely succeeded!
            val verifiedHealth = health.copy(authVerified = true, error = null)
            val updatedConfig = _state.value.config.copy(
                bridgeBaseUrl = baseUrl,
                bridgeAuthToken = authToken
            )
            if (persistOnSuccess) {
                store.save(updatedConfig)
            }

            val currentSelected = _state.value.selectedLogAccountId
            val nextSelected = if (accountsResp.accounts.any { it.accountId == currentSelected }) {
                currentSelected
            } else {
                accountsResp.accounts.firstOrNull()?.accountId.orEmpty()
            }

            _state.update {
                it.copy(
                    config = updatedConfig,
                    bridgeHealth = verifiedHealth,
                    isBridgeVerified = verifiedHealth.isFullyVerified(),
                    killSwitchActive = accountsResp.killSwitch,
                    accounts = accountsResp.accounts,
                    selectedLogAccountId = nextSelected,
                    selectedAccountHealth = if (nextSelected.isBlank()) null else it.selectedAccountHealth,
                    logs = if (nextSelected.isBlank()) emptyList() else it.logs,
                    isTestingBridge = false,
                    isLoading = false,
                    errorMessage = null,
                    statusBanner = "Bridge verified & connected (MongoDB OK, ${verifiedHealth.activeSessions} active sessions)."
                )
            }
            onVerified()
            if (nextSelected.isNotBlank()) {
                refreshLogsAndHealth(nextSelected)
            }
        }
    }

    fun toggleGlobalMaster(enabled: Boolean) {
        if (!_state.value.isBridgeVerified) {
            _state.update { it.copy(errorMessage = "Connect and verify your Render Bridge first.") }
            return
        }
        val updated = _state.value.config.copy(masterEnabled = enabled)
        store.save(updated)
        _state.update {
            it.copy(
                config = updated,
                errorMessage = null,
                statusBanner = if (enabled) "WhatsApp Automation enabled." else "WhatsApp Automation paused globally."
            )
        }
        scope.launch {
            _state.value.accounts.forEach { acc ->
                if (acc.status != "LOGGED_OUT") {
                    client.setAccountPaused(updated.bridgeBaseUrl, updated.bridgeAuthToken, acc.accountId, !enabled)
                }
            }
            refreshAll()
        }
    }

    fun requestPairingCode(label: String, phoneNumber: String, planTier: String) {
        if (!_state.value.isBridgeVerified) {
            _state.update { it.copy(errorMessage = "Bridge is not verified. Save and verify your real Render URL & Auth Token first.") }
            return
        }
        val digits = phoneNumber.filter { it.isDigit() }
        if (digits.length < 10 || digits.length > 15) {
            _state.update { it.copy(errorMessage = "Enter a valid WhatsApp phone number with country code (10–15 digits, e.g. 919876543210).") }
            return
        }
        val cfg = _state.value.config
        scope.launch {
            _state.update { it.copy(isPairingRequesting = true, errorMessage = null, statusBanner = null) }
            client.requestPairingCode(
                baseUrl = cfg.bridgeBaseUrl,
                token = cfg.bridgeAuthToken,
                userId = cfg.userId,
                label = label,
                phoneNumber = digits,
                plan = planTier
            ).fold(
                onSuccess = { session ->
                    _state.update {
                        it.copy(
                            isPairingRequesting = false,
                            activePairing = session,
                            statusBanner = "Real 8-digit pairing code generated. Enter it in WhatsApp -> Linked Devices."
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
            repeat(40) {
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
                    refreshAll()
                    return@launch
                } else if (status == "LOGGED_OUT" || status == "ERROR") {
                    _state.update {
                        it.copy(
                            activePairing = it.activePairing?.copy(status = status, isPolling = false),
                            errorMessage = res.getOrNull()?.account?.lastError ?: "Pairing failed ($status)."
                        )
                    }
                    return@launch
                }
            }
            _state.update {
                it.copy(
                    activePairing = it.activePairing?.copy(isPolling = false),
                    errorMessage = "Pairing code timed out before WhatsApp confirmed. Generate a fresh code to retry."
                )
            }
        }
    }

    fun dismissPairingCard() {
        pairingPollJob?.cancel()
        _state.update { it.copy(activePairing = null) }
        if (_state.value.isBridgeVerified) refreshAll()
    }

    fun toggleAccountMaster(accountId: String, enabled: Boolean) {
        if (!_state.value.isBridgeVerified) return
        val cfg = _state.value.config
        scope.launch {
            client.updateAccountMasterToggle(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId, enabled).fold(
                onSuccess = {
                    _state.update { it.copy(statusBanner = if (enabled) "Account automation ON." else "Account automation OFF.", errorMessage = null) }
                    refreshAll()
                },
                onFailure = { err ->
                    _state.update { it.copy(errorMessage = err.message, statusBanner = null) }
                }
            )
        }
    }

    fun setAccountPaused(accountId: String, pause: Boolean) {
        if (!_state.value.isBridgeVerified) return
        val cfg = _state.value.config
        scope.launch {
            client.setAccountPaused(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId, pause).fold(
                onSuccess = {
                    _state.update { it.copy(statusBanner = if (pause) "Account paused." else "Account resumed.", errorMessage = null) }
                    refreshAll()
                },
                onFailure = { err ->
                    _state.update { it.copy(errorMessage = err.message, statusBanner = null) }
                }
            )
        }
    }

    fun logoutAccount(accountId: String) {
        if (!_state.value.isBridgeVerified) return
        val cfg = _state.value.config
        scope.launch {
            client.logoutAccount(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId).fold(
                onSuccess = {
                    _state.update { it.copy(statusBanner = "WhatsApp session logged out cleanly.", errorMessage = null) }
                    refreshAll()
                },
                onFailure = { err ->
                    _state.update { it.copy(errorMessage = err.message, statusBanner = null) }
                }
            )
        }
    }

    fun selectAccountForLogs(accountId: String) {
        _state.update { it.copy(selectedLogAccountId = accountId, selectedAccountHealth = null, logs = emptyList(), logsErrorMessage = null) }
        refreshLogsAndHealth(accountId)
    }

    fun refreshLogsAndHealth(accountId: String = _state.value.selectedLogAccountId) {
        if (!_state.value.isBridgeVerified || accountId.isBlank()) return
        val cfg = _state.value.config
        scope.launch {
            _state.update { it.copy(isLoadingLogs = true, logsErrorMessage = null) }
            val statusRes = client.fetchAccountStatus(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId)
            val logsRes = client.fetchLogs(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId)
            val errMsg = statusRes.exceptionOrNull()?.message ?: logsRes.exceptionOrNull()?.message
            _state.update {
                it.copy(
                    isLoadingLogs = false,
                    selectedAccountHealth = statusRes.getOrNull()?.health,
                    logs = logsRes.getOrNull() ?: emptyList(),
                    logsErrorMessage = errMsg
                )
            }
        }
    }

    fun sendTestMessage(accountId: String, toPhone: String, message: String) {
        if (!_state.value.isBridgeVerified) return
        val digits = toPhone.filter { it.isDigit() }
        if (digits.length < 10 || digits.length > 15) {
            _state.update { it.copy(errorMessage = "Enter a valid recipient number with country code (10–15 digits).") }
            return
        }
        val cfg = _state.value.config
        scope.launch {
            _state.update { it.copy(isSendingTest = true, errorMessage = null, statusBanner = null) }
            client.sendTestMessage(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId, digits, message).fold(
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
