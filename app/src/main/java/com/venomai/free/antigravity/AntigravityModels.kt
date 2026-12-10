package com.venomai.free.antigravity

import kotlinx.serialization.Serializable

enum class AntigravityRoute(val title: String, val shortLabel: String) {
    CHAT("Antigravity Agent", "Chat"),
    HISTORY("Saved Sessions", "History"),
    PROJECTS("Projects & Templates", "Projects"),
    TERMINAL("Terminal & Packages", "Terminal"),
    FILES("Files & Code Editor", "Files"),
    PREVIEW("Live Preview", "Preview"),
    ACCOUNT_QUOTA("Account, Quota & Usage", "Account"),
    PERMISSIONS_CONFIG("Permissions & Agent Config", "Config")
}

enum class AntigravityAuthMode(val label: String) {
    NONE("Not Signed In"),
    CHROME_OAUTH("Chrome Google OAuth"),
    FREE_API_KEY("Free Gemini API Key")
}

@Serializable
data class AntigravityModelOption(
    val id: String,
    val displayName: String,
    val providerLabel: String,
    val freeQuotaNote: String,
    val supportsTools: Boolean = true,
    val supportsVision: Boolean = true
)

object AntigravityModelCatalog {
    val models: List<AntigravityModelOption> = listOf(
        AntigravityModelOption(
            id = "gemini-2.5-flash",
            displayName = "Gemini 2.5 Flash",
            providerLabel = "Google Free Tier",
            freeQuotaNote = "1M ctx • Free RPM/RPD • Fast Autonomous Coding"
        ),
        AntigravityModelOption(
            id = "gemini-2.5-pro",
            displayName = "Gemini 2.5 Pro",
            providerLabel = "Google Free Tier",
            freeQuotaNote = "Deep Reasoning • Free Tier • Complex Architecture"
        ),
        AntigravityModelOption(
            id = "gemini-2.0-flash",
            displayName = "Gemini 2.0 Flash",
            providerLabel = "Google Free Tier",
            freeQuotaNote = "Low Latency • Free Tier • Rapid Edits"
        ),
        AntigravityModelOption(
            id = "gemini-2.0-flash-lite",
            displayName = "Gemini 2.0 Flash-Lite",
            providerLabel = "Google Free Tier",
            freeQuotaNote = "Highest Free Quota • Fast Shell & File Ops"
        )
    )

    fun findById(id: String?): AntigravityModelOption =
        models.firstOrNull { it.id == id } ?: models.first()
}

@Serializable
data class AntigravityAccountState(
    val authMode: AntigravityAuthMode = AntigravityAuthMode.NONE,
    val googleName: String = "",
    val googleEmail: String = "",
    val googlePictureUrl: String = "",
    val googleSubId: String = "",
    val oauthClientId: String = "",
    val oauthClientSecret: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val tokenExpiresAtMs: Long = 0L,
    val freeApiKey: String = "",
    val isAuthenticating: Boolean = false,
    val authStatusMessage: String = "Sign in with Chrome (Google OAuth) or add a Free Gemini API Key.",
    val lastAuthError: String = ""
) {
    fun hasValidCredential(): Boolean = when (authMode) {
        AntigravityAuthMode.CHROME_OAUTH -> accessToken.isNotBlank() || refreshToken.isNotBlank()
        AntigravityAuthMode.FREE_API_KEY -> freeApiKey.isNotBlank()
        AntigravityAuthMode.NONE -> accessToken.isNotBlank() || freeApiKey.isNotBlank()
    }

    fun maskedCredential(): String {
        val raw = when {
            accessToken.isNotBlank() -> accessToken
            freeApiKey.isNotBlank() -> freeApiKey
            else -> ""
        }
        if (raw.length <= 10) return if (raw.isBlank()) "Not Set" else "••••••"
        return "${raw.take(6)}••••${raw.takeLast(4)}"
    }
}

@Serializable
data class ModelUsageStat(
    val modelId: String,
    val requests: Int = 0,
    val promptTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val totalTokens: Long = 0L
)

@Serializable
data class AntigravityUsageState(
    val dailyDateKey: String = "",
    val totalRequestsToday: Int = 0,
    val totalRequestsAllTime: Int = 0,
    val promptTokensToday: Long = 0L,
    val outputTokensToday: Long = 0L,
    val totalTokensToday: Long = 0L,
    val totalTokensAllTime: Long = 0L,
    val lastRequestLatencyMs: Long = 0L,
    val lastHttpStatus: Int = 0,
    val lastRateLimitRemaining: String = "",
    val lastError: String = "",
    val perModelUsage: Map<String, ModelUsageStat> = emptyMap()
)

@Serializable
data class AntigravityPermissionsConfig(
    val autoWriteFiles: Boolean = true,
    val autoRunShell: Boolean = true,
    val allowNetworkDownloads: Boolean = true,
    val allowArchiveUnpack: Boolean = true,
    val allowChromePreview: Boolean = true,
    val customSystemPrompt: String = ""
)

enum class AntigravityTemplate(
    val id: String,
    val label: String,
    val badge: String,
    val description: String
) {
    REACT_18("react18", "React 18 + Tailwind", "REACT", "Full client-side React 18 + Babel + Tailwind live-preview app"),
    HTML_JS("htmljs", "HTML / CSS / JS", "WEB", "Clean multi-file static web app with instant localhost server"),
    SHELL_SCRIPT("shell", "Shell & Automation", "SH", "In-app Termux-style scripts, curl fetchers, and JSON/archive tools"),
    KOTLIN_ANDROID("kotlin", "Android Kotlin Module", "KT", "Kotlin + Jetpack Compose source workspace with gradle structure")
}

@Serializable
data class AntigravityProject(
    val id: String,
    val name: String,
    val templateId: String,
    val rootPath: String,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

data class AntigravityFileEntry(
    val relativePath: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long
)

@Serializable
data class AgentToolExecution(
    val id: String,
    val toolName: String,
    val argsSummary: String,
    val output: String,
    val isError: Boolean = false,
    val durationMs: Long = 0L
)

@Serializable
data class TokenUsageSnapshot(
    val promptTokens: Int = 0,
    val outputTokens: Int = 0,
    val totalTokens: Int = 0,
    val modelId: String = ""
)

@Serializable
data class AntigravityMessage(
    val id: String,
    val role: String, // "user" | "assistant" | "system"
    val text: String,
    val attachedFiles: List<String> = emptyList(),
    val attachedImageName: String? = null,
    val attachedImageBase64: String? = null,
    val toolExecutions: List<AgentToolExecution> = emptyList(),
    val tokenUsage: TokenUsageSnapshot? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

@Serializable
data class AntigravityChatSession(
    val id: String,
    val title: String,
    val projectId: String,
    val modelId: String,
    val messages: List<AntigravityMessage> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class TerminalLine(
    val id: String,
    val text: String,
    val isError: Boolean = false,
    val isCommand: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)


data class AntigravityBridgeUiState(
    val isBridgeOnline: Boolean = false,
    val isBridgeStarting: Boolean = false,
    val isHubOnline: Boolean = false,
    val isAgyCliInstalled: Boolean = false,
    val bridgePort: Int = 1234,
    val hubPort: Int = 1235,
    val bridgeVersion: String = "",
    val statusMessage: String = "AGY IDE Bridge ready to start",
    val lastError: String = "",
    val accounts: List<com.venomai.free.antigravity.runtime.BridgeAccountEntry> = emptyList(),
    val quotas: List<com.venomai.free.antigravity.runtime.BridgeQuotaEntry> = emptyList(),
    val bridgeModels: List<AntigravityModelOption> = emptyList(),
    val logs: List<String> = emptyList()
)

data class AntigravityUiState(
    val currentRoute: AntigravityRoute = AntigravityRoute.CHAT,
    val selectedModelId: String = AntigravityModelCatalog.models.first().id,
    val account: AntigravityAccountState = AntigravityAccountState(),
    val usage: AntigravityUsageState = AntigravityUsageState(),
    val permissions: AntigravityPermissionsConfig = AntigravityPermissionsConfig(),
    val projects: List<AntigravityProject> = emptyList(),
    val activeProject: AntigravityProject? = null,
    val projectFiles: List<AntigravityFileEntry> = emptyList(),
    val openFilePath: String = "",
    val openFileContent: String = "",
    val isFileDirty: Boolean = false,
    val sessions: List<AntigravityChatSession> = emptyList(),
    val activeSessionId: String = "",
    val isAgentRunning: Boolean = false,
    val agentLiveStatus: String = "",
    val terminalLines: List<TerminalLine> = emptyList(),
    val currentTerminalDir: String = "",
    val isShellRunning: Boolean = false,
    val lastTerminalError: String = "",
    val previewUrl: String = "",
    val isPreviewRunning: Boolean = false,
    val bridge: AntigravityBridgeUiState = AntigravityBridgeUiState(),
    val statusBanner: String? = null
) {
    fun activeSession(): AntigravityChatSession? =
        sessions.firstOrNull { it.id == activeSessionId }
}
