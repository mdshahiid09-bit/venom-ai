package com.venomai.free.whatsapp

import android.content.Context
import com.venomai.free.data.remote.RemoteWhatsAppAutomationConfig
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
    private var lastSyncedBridgeKey: String = ""

    /**
     * Automatically syncs live Render Bridge URL, Auth Token, and real-time Admin toggles
     * published by Owner Admin Panel in Firebase RTDB (`/public/whatsapp_automation`).
     * End users never have to enter Render URL or Auth Token manually.
     */
    fun applyRemoteConfig(remote: RemoteWhatsAppAutomationConfig) {
        val bridgeKey = "${remote.enabled}|${remote.killSwitch}|${remote.bridgeUrl}|${remote.bridgeAuthToken}"
        _state.update {
            it.copy(
                remoteConfig = remote,
                killSwitchActive = remote.killSwitch || !remote.enabled
            )
        }

        if (!remote.enabled || remote.killSwitch) {
            lastSyncedBridgeKey = bridgeKey
            _state.update {
                it.copy(
                    isBridgeVerified = false,
                    isTestingBridge = false,
                    isLoading = false,
                    accounts = emptyList(),
                    rules = emptyList(),
                    memories = emptyList(),
                    schedules = emptyList(),
                    logs = emptyList(),
                    selectedAccountHealth = null,
                    statusBanner = null,
                    errorMessage = remote.noticeMessage.ifBlank {
                        if (remote.killSwitch) "WhatsApp Automation is currently paused by Owner Admin."
                        else "WhatsApp Automation is currently disabled or being configured by Admin."
                    }
                )
            }
            return
        }

        val validationError = client.validateBridgeInputs(remote.bridgeUrl, remote.bridgeAuthToken)
        if (validationError != null) {
            lastSyncedBridgeKey = bridgeKey
            _state.update {
                it.copy(
                    isBridgeVerified = false,
                    isTestingBridge = false,
                    isLoading = false,
                    accounts = emptyList(),
                    errorMessage = validationError
                )
            }
            return
        }

        if (bridgeKey != lastSyncedBridgeKey || !_state.value.isBridgeVerified) {
            lastSyncedBridgeKey = bridgeKey
            val syncedCfg = _state.value.config.copy(
                bridgeBaseUrl = remote.bridgeUrl.trim().trimEnd('/'),
                bridgeAuthToken = remote.bridgeAuthToken.trim()
            )
            store.save(syncedCfg)
            _state.update { it.copy(config = syncedCfg) }
            verifyAndRefresh(syncedCfg.bridgeBaseUrl, syncedCfg.bridgeAuthToken)
        }
    }

    fun refreshAll() {
        val remote = _state.value.remoteConfig
        if (!remote.enabled || remote.killSwitch) {
            applyRemoteConfig(remote)
            return
        }
        val cfg = _state.value.config
        val validationError = client.validateBridgeInputs(cfg.bridgeBaseUrl, cfg.bridgeAuthToken)
        if (validationError != null) {
            _state.update { it.copy(isBridgeVerified = false, errorMessage = validationError) }
            return
        }
        verifyAndRefresh(cfg.bridgeBaseUrl, cfg.bridgeAuthToken)
    }

    private fun verifyAndRefresh(baseUrl: String, authToken: String) {
        scope.launch {
            _state.update { it.copy(isTestingBridge = true, isLoading = true, errorMessage = null, statusBanner = null) }

            val health = client.checkHealth(baseUrl).getOrElse { err ->
                val msg = err.message ?: "WhatsApp Automation server is currently unreachable."
                _state.update {
                    it.copy(
                        isTestingBridge = false,
                        isLoading = false,
                        isBridgeVerified = false,
                        bridgeHealth = WhatsAppBridgeHealth(ok = false, status = "offline", error = msg),
                        accounts = emptyList(),
                        errorMessage = msg
                    )
                }
                return@launch
            }

            val accountsResp = client.fetchAccounts(baseUrl, authToken, _state.value.config.userId).getOrElse { err ->
                val msg = err.message ?: "Bridge authentication failed."
                _state.update {
                    it.copy(
                        isTestingBridge = false,
                        isLoading = false,
                        isBridgeVerified = false,
                        bridgeHealth = health.copy(authVerified = false, error = msg),
                        accounts = emptyList(),
                        errorMessage = msg
                    )
                }
                return@launch
            }

            val verifiedHealth = health.copy(authVerified = true, error = null)
            val curSel = _state.value.selectedAccountId
            val nextSel = if (accountsResp.accounts.any { it.accountId == curSel }) {
                curSel
            } else {
                accountsResp.accounts.firstOrNull()?.accountId.orEmpty()
            }

            _state.update {
                it.copy(
                    bridgeHealth = verifiedHealth,
                    isBridgeVerified = verifiedHealth.isFullyVerified(),
                    killSwitchActive = accountsResp.killSwitch || it.remoteConfig.killSwitch,
                    accounts = accountsResp.accounts,
                    selectedAccountId = nextSel,
                    isTestingBridge = false,
                    isLoading = false,
                    errorMessage = null,
                    statusBanner = "Connected to Venom WhatsApp Server (${verifiedHealth.activeSessions} active)"
                )
            }
            if (nextSel.isNotBlank()) {
                refreshAccountDetails(nextSel)
            }
        }
    }

    fun selectAccount(accountId: String) {
        _state.update { it.copy(selectedAccountId = accountId) }
        refreshAccountDetails(accountId)
    }

    fun refreshAccountDetails(accountId: String = _state.value.selectedAccountId) {
        if (!_state.value.isBridgeVerified || accountId.isBlank()) return
        val cfg = _state.value.config
        scope.launch {
            _state.update { it.copy(isLoadingDetails = true) }
            val statusRes = client.fetchAccountStatus(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId)
            val rulesRes = client.fetchRules(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId)
            val memRes = client.fetchMemories(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId)
            val schRes = client.fetchSchedules(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId)
            val logsRes = client.fetchLogs(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId)

            _state.update { s ->
                val updatedAcc = statusRes.getOrNull()?.account
                val updatedList = if (updatedAcc != null) {
                    s.accounts.map { if (it.accountId == updatedAcc.accountId) updatedAcc else it }
                } else s.accounts
                s.copy(
                    isLoadingDetails = false,
                    accounts = updatedList,
                    selectedAccountHealth = statusRes.getOrNull()?.health,
                    rules = rulesRes.getOrNull() ?: s.rules,
                    memories = memRes.getOrNull() ?: s.memories,
                    schedules = schRes.getOrNull() ?: s.schedules,
                    logs = logsRes.getOrNull() ?: s.logs
                )
            }
        }
    }

    fun toggleGlobalMaster(enabled: Boolean) {
        if (!_state.value.isBridgeVerified) return
        val updated = _state.value.config.copy(masterEnabled = enabled)
        store.save(updated)
        _state.update { it.copy(config = updated, statusBanner = if (enabled) "Automation ON" else "Automation Paused") }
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
        if (!_state.value.isBridgeVerified) return
        if (!_state.value.remoteConfig.pairingEnabled) {
            _state.update { it.copy(errorMessage = "New WhatsApp pairing is currently disabled by Admin.") }
            return
        }
        val digits = phoneNumber.filter { it.isDigit() }
        if (digits.length < 11 || digits.length > 15) {
            _state.update { it.copy(errorMessage = "Include country code before your number (e.g., 91 + 10-digit Indian number).") }
            return
        }
        val cfg = _state.value.config
        scope.launch {
            _state.update { it.copy(isPairingRequesting = true, errorMessage = null, statusBanner = null) }
            client.requestPairingCode(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, cfg.userId, label, digits, planTier).fold(
                onSuccess = { session ->
                    _state.update {
                        it.copy(
                            isPairingRequesting = false,
                            activePairing = session,
                            statusBanner = "8-digit pairing code ready. Paste it in WhatsApp -> Linked Devices."
                        )
                    }
                    startPairingPoller(session.accountId)
                },
                onFailure = { err ->
                    _state.update { it.copy(isPairingRequesting = false, errorMessage = "Pairing failed: ${err.message}") }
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
                    _state.update { it.copy(activePairing = null, statusBanner = "WhatsApp account connected and ONLINE.") }
                    refreshAll()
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
            _state.update { it.copy(activePairing = it.activePairing?.copy(isPolling = false)) }
        }
    }

    fun dismissPairingCard() {
        pairingPollJob?.cancel()
        _state.update { it.copy(activePairing = null) }
        if (_state.value.isBridgeVerified) refreshAll()
    }

    fun updateToggles(accountId: String, toggles: WhatsAppToggles) {
        val cfg = _state.value.config
        scope.launch {
            client.updateAccountConfig(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId, toggles = toggles).fold(
                onSuccess = { acc ->
                    _state.update { s ->
                        s.copy(
                            accounts = s.accounts.map { if (it.accountId == acc.accountId) acc else it },
                            statusBanner = "Automation toggles updated.",
                            errorMessage = null
                        )
                    }
                },
                onFailure = { err -> _state.update { it.copy(errorMessage = err.message) } }
            )
        }
    }

    fun savePersonaAndAi(
        accountId: String,
        provider: String,
        model: String,
        apiKey: String,
        persona: WhatsAppPersonaConfig
    ) {
        val cfg = _state.value.config
        scope.launch {
            client.updateAccountConfig(
                baseUrl = cfg.bridgeBaseUrl,
                token = cfg.bridgeAuthToken,
                accountId = accountId,
                aiProvider = provider,
                aiModel = model,
                aiApiKey = apiKey,
                persona = persona
            ).fold(
                onSuccess = { acc ->
                    _state.update { s ->
                        s.copy(
                            accounts = s.accounts.map { if (it.accountId == acc.accountId) acc else it },
                            statusBanner = "AI Persona & model settings saved.",
                            errorMessage = null
                        )
                    }
                },
                onFailure = { err -> _state.update { it.copy(errorMessage = err.message) } }
            )
        }
    }

    fun fetchLiveAiModels(provider: String, apiKey: String) {
        val cfg = _state.value.config
        if (apiKey.trim().isBlank()) {
            _state.update { it.copy(errorMessage = "Enter your free $provider API key first to fetch live models.") }
            return
        }
        scope.launch {
            _state.update { it.copy(isFetchingAiModels = true, errorMessage = null) }
            client.fetchLiveAiModels(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, provider, apiKey).fold(
                onSuccess = { models ->
                    _state.update {
                        it.copy(
                            isFetchingAiModels = false,
                            fetchedAiModels = models,
                            statusBanner = "Fetched ${models.size} live $provider models."
                        )
                    }
                },
                onFailure = { err ->
                    _state.update { it.copy(isFetchingAiModels = false, errorMessage = "Model fetch failed: ${err.message}") }
                }
            )
        }
    }

    fun saveHandover(accountId: String, handover: WhatsAppHandoverConfig) {
        val cfg = _state.value.config
        scope.launch {
            client.updateAccountConfig(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId, handover = handover).fold(
                onSuccess = { acc ->
                    _state.update { s ->
                        s.copy(
                            accounts = s.accounts.map { if (it.accountId == acc.accountId) acc else it },
                            statusBanner = "Human Handover updated (${handover.pauseMinutes} min pause).",
                            errorMessage = null
                        )
                    }
                },
                onFailure = { err -> _state.update { it.copy(errorMessage = err.message) } }
            )
        }
    }

    fun saveFilters(accountId: String, filters: WhatsAppFiltersConfig) {
        val cfg = _state.value.config
        scope.launch {
            client.updateAccountConfig(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId, filters = filters).fold(
                onSuccess = { acc ->
                    _state.update { s ->
                        s.copy(
                            accounts = s.accounts.map { if (it.accountId == acc.accountId) acc else it },
                            statusBanner = "Contact & Group filters saved.",
                            errorMessage = null
                        )
                    }
                },
                onFailure = { err -> _state.update { it.copy(errorMessage = err.message) } }
            )
        }
    }

    fun addRule(accountId: String, name: String, type: String, pattern: String, replyText: String) {
        val cfg = _state.value.config
        scope.launch {
            client.createRule(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId, name, type, pattern, replyText).fold(
                onSuccess = {
                    _state.update { it.copy(statusBanner = "Smart rule added.", errorMessage = null) }
                    refreshAccountDetails(accountId)
                },
                onFailure = { err -> _state.update { it.copy(errorMessage = err.message) } }
            )
        }
    }

    fun toggleRule(accountId: String, ruleId: String, enabled: Boolean) {
        val cfg = _state.value.config
        scope.launch {
            client.toggleRule(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId, ruleId, enabled).fold(
                onSuccess = { refreshAccountDetails(accountId) },
                onFailure = { err -> _state.update { it.copy(errorMessage = err.message) } }
            )
        }
    }

    fun deleteRule(accountId: String, ruleId: String) {
        val cfg = _state.value.config
        scope.launch {
            client.deleteRule(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId, ruleId).fold(
                onSuccess = {
                    _state.update { it.copy(statusBanner = "Rule deleted.") }
                    refreshAccountDetails(accountId)
                },
                onFailure = { err -> _state.update { it.copy(errorMessage = err.message) } }
            )
        }
    }

    fun updateContactMemoryOrCrm(
        accountId: String,
        jid: String,
        facts: List<String>? = null,
        pinnedNotes: List<String>? = null,
        leadStage: String? = null,
        leadValue: String? = null
    ) {
        val cfg = _state.value.config
        scope.launch {
            client.updateMemory(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId, jid, facts = facts, pinnedNotes = pinnedNotes, leadStage = leadStage, leadValue = leadValue).fold(
                onSuccess = {
                    _state.update { it.copy(statusBanner = "Contact record updated.", errorMessage = null) }
                    refreshAccountDetails(accountId)
                },
                onFailure = { err -> _state.update { it.copy(errorMessage = err.message) } }
            )
        }
    }

    fun deleteContactMemory(accountId: String, jid: String) {
        val cfg = _state.value.config
        scope.launch {
            client.deleteMemory(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId, jid).fold(
                onSuccess = {
                    _state.update { it.copy(statusBanner = "Contact memory deleted.") }
                    refreshAccountDetails(accountId)
                },
                onFailure = { err -> _state.update { it.copy(errorMessage = err.message) } }
            )
        }
    }

    fun createSchedule(accountId: String, recipientsRaw: String, message: String, minDelaySec: Int, maxDelaySec: Int) {
        val recipients = recipientsRaw.split(",", "\n", ";")
            .map { it.filter { ch -> ch.isDigit() } }
            .filter { it.length in 10..15 }
            .distinct()
        if (recipients.isEmpty()) {
            _state.update { it.copy(errorMessage = "Enter at least one valid 10–15 digit phone number with country code.") }
            return
        }
        val cfg = _state.value.config
        scope.launch {
            client.createSchedule(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId, recipients, message, minDelaySec, maxDelaySec).fold(
                onSuccess = {
                    _state.update { it.copy(statusBanner = "Scheduled safe broadcast for ${recipients.size} recipient(s).", errorMessage = null) }
                    refreshAccountDetails(accountId)
                },
                onFailure = { err -> _state.update { it.copy(errorMessage = err.message) } }
            )
        }
    }

    fun deleteSchedule(accountId: String, scheduleId: String) {
        val cfg = _state.value.config
        scope.launch {
            client.deleteSchedule(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId, scheduleId).fold(
                onSuccess = { refreshAccountDetails(accountId) },
                onFailure = { err -> _state.update { it.copy(errorMessage = err.message) } }
            )
        }
    }

    fun setAccountPaused(accountId: String, pause: Boolean) {
        val cfg = _state.value.config
        scope.launch {
            client.setAccountPaused(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId, pause).fold(
                onSuccess = { refreshAll() },
                onFailure = { err -> _state.update { it.copy(errorMessage = err.message) } }
            )
        }
    }

    fun logoutAccount(accountId: String) {
        val cfg = _state.value.config
        scope.launch {
            client.logoutAccount(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId).fold(
                onSuccess = {
                    _state.update { it.copy(statusBanner = "WhatsApp session logged out cleanly.") }
                    refreshAll()
                },
                onFailure = { err -> _state.update { it.copy(errorMessage = err.message) } }
            )
        }
    }

    fun deleteAccount(accountId: String) {
        val cfg = _state.value.config
        scope.launch {
            client.deleteAccount(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId).fold(
                onSuccess = {
                    _state.update { it.copy(statusBanner = "Account entry removed.") }
                    refreshAll()
                },
                onFailure = { err -> _state.update { it.copy(errorMessage = err.message) } }
            )
        }
    }

    fun sendTestMessage(accountId: String, toPhone: String, message: String) {
        val digits = toPhone.filter { it.isDigit() }
        if (digits.length < 11 || digits.length > 15) {
            _state.update { it.copy(errorMessage = "Enter recipient number with country code (e.g., 919876543210).") }
            return
        }
        val cfg = _state.value.config
        scope.launch {
            _state.update { it.copy(isSendingTest = true, errorMessage = null, statusBanner = null) }
            client.sendTestMessage(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, accountId, digits, message).fold(
                onSuccess = { jid ->
                    val display = jid.substringBefore("@").substringBefore(":")
                    _state.update { it.copy(isSendingTest = false, statusBanner = "WhatsApp message sent to +$display.") }
                    refreshAccountDetails(accountId)
                },
                onFailure = { err -> _state.update { it.copy(isSendingTest = false, errorMessage = err.message ?: "Failed to send message.") } }
            )
        }
    }

    fun close() {
        pairingPollJob?.cancel()
        scope.cancel()
    }
}
