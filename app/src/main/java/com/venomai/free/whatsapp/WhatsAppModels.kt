package com.venomai.free.whatsapp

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
    val totalIncoming: Int = 0,
    val totalAutoReplies: Int = 0,
    val totalManualSends: Int = 0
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
    val bridgeHealth: WhatsAppBridgeHealth = WhatsAppBridgeHealth(),
    val isBridgeVerified: Boolean = false,
    val killSwitchActive: Boolean = false,
    val accounts: List<WhatsAppAccount> = emptyList(),
    val activePairing: WhatsAppPairingSession? = null,
    val selectedLogAccountId: String = "",
    val selectedAccountHealth: WhatsAppAntiBanHealth? = null,
    val logs: List<WhatsAppLogEntry> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingLogs: Boolean = false,
    val isPairingRequesting: Boolean = false,
    val isTestingBridge: Boolean = false,
    val isSendingTest: Boolean = false,
    val statusBanner: String? = null,
    val errorMessage: String? = null,
    val logsErrorMessage: String? = null
)
