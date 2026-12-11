package com.venomai.free.whatsapp

import com.venomai.free.data.remote.RemoteWhatsAppAutomationConfig

data class WhatsAppBridgeConfig(
    val bridgeBaseUrl: String = "",
    val bridgeAuthToken: String = "",
    val masterEnabled: Boolean = true,
    val userId: String = "venom_user",
    val selectedAccountId: String = ""
) {
    fun isConfigured(): Boolean = bridgeBaseUrl.trim().isNotBlank() && bridgeAuthToken.trim().isNotBlank()
}

data class WhatsAppBridgeHealth(
    val ok: Boolean = false,
    val service: String = "",
    val status: String = "disconnected",
    val dbConnected: Boolean = false,
    val authVerified: Boolean = false,
    val activeSessions: Int = 0,
    val uptimeSec: Long = 0L,
    val error: String? = null
) {
    fun isFullyVerified(): Boolean =
        ok && service == EXPECTED_SERVICE_NAME && dbConnected && authVerified

    companion object {
        const val EXPECTED_SERVICE_NAME = "venom-whatsapp-bridge"
    }
}

data class WhatsAppToggles(
    val masterEnabled: Boolean = true,
    val aiAutoReply: Boolean = true,
    val smartRules: Boolean = true,
    val contactMemory: Boolean = true,
    val humanHandover: Boolean = true,
    val schedulerEnabled: Boolean = true,
    val crmTracking: Boolean = true,
    val liveVoiceAndTranscriptSend: Boolean = true
)

data class WhatsAppAiConfig(
    val provider: String = "groq", // groq | gemini | openrouter
    val model: String = "",        // Zero hardcoded models
    val hasApiKey: Boolean = false
)

data class WhatsAppPersonaConfig(
    val systemPrompt: String = "You are a polite, helpful WhatsApp assistant replying concisely on behalf of the owner.",
    val tone: String = "Friendly & Professional",
    val language: String = "Hinglish / Auto-match user",
    val cooldownSeconds: Int = 15,
    val workingHoursEnabled: Boolean = false,
    val workingHoursStart: String = "09:00",
    val workingHoursEnd: String = "21:00",
    val timezone: String = "Asia/Kolkata"
)

data class WhatsAppHandoverConfig(
    val enabled: Boolean = true,
    val pauseMinutes: Int = 30
)

data class WhatsAppFiltersConfig(
    val mode: String = "blacklist", // all | whitelist | blacklist
    val whitelist: List<String> = emptyList(),
    val blacklist: List<String> = emptyList(),
    val replyInGroups: Boolean = false,
    val allowedGroups: List<String> = emptyList(),
    val blockedGroups: List<String> = emptyList()
)

data class WhatsAppAntiBanHealth(
    val score: Int = 0,
    val status: String = "UNKNOWN", // HEALTHY | CAUTION | THROTTLED
    val sentLastMinute: Int = 0,
    val maxPerMinute: Int = 6,
    val sentLastDay: Int = 0,
    val maxPerDay: Int = 150,
    val throttledEvents: Int = 0
)

data class WhatsAppAccount(
    val accountId: String,
    val label: String,
    val phoneNumber: String,
    val status: String, // PAIRING | ONLINE | OFFLINE | PAUSED | LOGGED_OUT | ERROR
    val plan: String = "FREE",
    val paused: Boolean = false,
    val lastPairingCode: String? = null,
    val lastError: String? = null,
    val toggles: WhatsAppToggles = WhatsAppToggles(),
    val aiConfig: WhatsAppAiConfig = WhatsAppAiConfig(),
    val persona: WhatsAppPersonaConfig = WhatsAppPersonaConfig(),
    val handoverConfig: WhatsAppHandoverConfig = WhatsAppHandoverConfig(),
    val filters: WhatsAppFiltersConfig = WhatsAppFiltersConfig(),
    val totalIncoming: Int = 0,
    val totalAutoReplies: Int = 0,
    val totalManualSends: Int = 0
)

data class WhatsAppSmartRule(
    val ruleId: String,
    val name: String,
    val type: String, // keyword | exact | regex | welcome | away
    val pattern: String,
    val replyText: String,
    val enabled: Boolean = true,
    val priority: Int = 100,
    val hitCount: Int = 0
)

data class WhatsAppContactMemory(
    val jid: String,
    val name: String = "",
    val phone: String = "",
    val facts: List<String> = emptyList(),
    val pinnedNotes: List<String> = emptyList(),
    val leadStage: String = "NEW", // NEW | QUALIFIED | PROPOSAL | WON | LOST
    val leadValue: String = "",
    val followUpAt: String = "",
    val lastMessageText: String = "",
    val lastInteractionAt: String = "",
    val manualPauseUntil: String = ""
)

data class WhatsAppScheduleJob(
    val scheduleId: String,
    val recipients: List<String> = emptyList(),
    val message: String = "",
    val minDelaySec: Int = 12,
    val maxDelaySec: Int = 25,
    val status: String = "PENDING", // PENDING | RUNNING | COMPLETED | FAILED
    val sentCount: Int = 0,
    val failedCount: Int = 0,
    val nextRunAt: String = ""
)

data class WhatsAppPairingSession(
    val accountId: String,
    val phoneNumber: String,
    val pairingCode: String,
    val status: String = "PAIRING",
    val isPolling: Boolean = true
)

data class WhatsAppLogEntry(
    val event: String,
    val level: String, // info | warn | error
    val jid: String? = null,
    val detail: String = "",
    val createdAt: String = ""
)

data class WhatsAppAutomationUiState(
    val config: WhatsAppBridgeConfig = WhatsAppBridgeConfig(),
    val remoteConfig: RemoteWhatsAppAutomationConfig = RemoteWhatsAppAutomationConfig(),
    val bridgeHealth: WhatsAppBridgeHealth = WhatsAppBridgeHealth(),
    val isBridgeVerified: Boolean = false,
    val killSwitchActive: Boolean = false,
    val accounts: List<WhatsAppAccount> = emptyList(),
    val selectedAccountId: String = "",
    val activePairing: WhatsAppPairingSession? = null,
    val selectedAccountHealth: WhatsAppAntiBanHealth? = null,
    val rules: List<WhatsAppSmartRule> = emptyList(),
    val memories: List<WhatsAppContactMemory> = emptyList(),
    val schedules: List<WhatsAppScheduleJob> = emptyList(),
    val logs: List<WhatsAppLogEntry> = emptyList(),
    val fetchedAiModels: List<String> = emptyList(),
    val isFetchingAiModels: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingDetails: Boolean = false,
    val isPairingRequesting: Boolean = false,
    val isTestingBridge: Boolean = false,
    val isSendingTest: Boolean = false,
    val statusBanner: String? = null,
    val errorMessage: String? = null
) {
    fun selectedAccount(): WhatsAppAccount? =
        accounts.firstOrNull { it.accountId == selectedAccountId } ?: accounts.firstOrNull()
}
