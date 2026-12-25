package com.venomai.free.taskagent

import com.venomai.free.terminal.PendingDestructiveAction
import com.venomai.free.terminal.TrashEntry
import kotlinx.serialization.Serializable

@Serializable
enum class TaskAiProvider(
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultFastModel: String = "",
    val defaultHeavyModel: String = "",
    val suggestedModels: List<String> = emptyList()
) {
    OPENROUTER(
        displayName = "OpenRouter",
        defaultBaseUrl = "https://openrouter.ai/api/v1"
    ),
    GROQ(
        displayName = "Groq",
        defaultBaseUrl = "https://api.groq.com/openai/v1"
    ),
    GEMINI(
        displayName = "Google Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta"
    ),
    OPENAI(
        displayName = "OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1"
    ),
    DEEPSEEK(
        displayName = "DeepSeek",
        defaultBaseUrl = "https://api.deepseek.com/v1"
    ),
    ANTIGRAVITY_CLI(
        displayName = "Venom Code",
        defaultBaseUrl = "http://127.0.0.1:8787"
    ),
    CUSTOM(
        displayName = "Custom OpenAI-Compatible",
        defaultBaseUrl = ""
    )
}

@Serializable
data class CachedProviderModels(
    val models: List<String> = emptyList(),
    val fetchedAtMs: Long = 0L
)

@Serializable
enum class ImageGenProvider(
    val displayName: String,
    val defaultModel: String = "",
    val suggestedModels: List<String> = emptyList()
) {
    GEMINI_IMAGEN(displayName = "Google Gemini / Imagen"),
    OPENROUTER_IMAGE(displayName = "OpenRouter / Flux"),
    OPENAI_DALLE(displayName = "OpenAI Image"),
    CUSTOM_IMAGE(displayName = "Custom Image Endpoint")
}

@Serializable
enum class VideoGenProvider(
    val displayName: String,
    val defaultModel: String = "",
    val suggestedModels: List<String> = emptyList()
) {
    GOOGLE_VEO_FLOW(displayName = "Google Flow / Veo (Gemini API)"),
    CUSTOM_VIDEO_API(displayName = "Custom Video API (Replicate / Fal / Kling)")
}

@Serializable
enum class TaskOutputStyle(val displayName: String, val instruction: String) {
    BALANCED("Balanced", "Be clear, practical, and well-structured."),
    DETAILED("Detailed", "Write thorough, rich, well-organized content with clear headings and examples."),
    CONCISE("Concise", "Keep answers and files short, crisp, and straight to the point."),
    DEVELOPER("Developer / Code", "Focus on clean code, technical accuracy, and structured markdown.")
}

@Serializable
data class TaskMacro(
    val id: String,
    val title: String,
    val prompt: String,
    val enabled: Boolean = true
)

@Serializable
data class TaskAgentConfig(
    // 1. AI Configuration (Clean + Simple + Powerful — zero hardcoded model IDs)
    val primaryProvider: TaskAiProvider = TaskAiProvider.ANTIGRAVITY_CLI,
    val primaryModel: String = "",
    val fastModel: String = "",
    val heavyModel: String = "",
    val savedModelsByProvider: Map<String, String> = emptyMap(),
    val needsValidationProviders: Set<String> = emptySet(),
    val useHeavyModelForComplex: Boolean = false,
    val customBaseUrl: String = "",
    val agyBridgeUrl: String = "http://127.0.0.1:8787",
    val agyEffort: String = "high",
    val agyMode: String = "accept-edits",
    val agyAgent: String = "",
    val agySandbox: Boolean = true,
    val agyContinueSession: Boolean = true,
    val agyKeepAlive24x7: Boolean = false,
    val preferNativeTermuxBridge: Boolean = false,
    val agyVoiceMilestonesEnabled: Boolean = true,
    val autoOpenLocalhostPreview: Boolean = false,
    val webSearchMode: AgyWebSearchMode = AgyWebSearchMode.AUTO,
    val codingWorkspaceMode: String = "SANDBOX", // "SANDBOX" or "CUSTOM"
    val customCodingWorkspacePath: String = "/storage/emulated/0/Venom Ai",
    val fallbackEnabled: Boolean = false,
    val fallbackProvider: TaskAiProvider = TaskAiProvider.GROQ,
    val fallbackModel: String = "",
    val temperature: Double = 0.35,
    val maxTokens: Int = 2048,

    // 2. Image & Video Generation (Google Flow / Veo + Imagen / Flux / Custom)
    val imageProvider: ImageGenProvider = ImageGenProvider.GEMINI_IMAGEN,
    val imageModel: String = "",
    val imageAspectRatio: String = "1:1",
    val customImageBaseUrl: String = "",
    val videoProvider: VideoGenProvider = VideoGenProvider.GOOGLE_VEO_FLOW,
    val videoModel: String = "",
    val videoAspectRatio: String = "16:9",
    val customVideoEndpointUrl: String = "",

    // 3. Workspace & Storage Paths
    val defaultWorkingDir: String = "/storage/emulated/0",
    val defaultOutputSubfolder: String = "VenomTasks",
    val protectedFolders: List<String> = listOf("Android/data", "Android/obb", "DCIM/Camera"),

    // 4. Safety & Confirmation Rules
    val requireDeleteConfirmation: Boolean = true,
    val requireOverwriteConfirmation: Boolean = true,
    val blockDestructiveShell: Boolean = true,
    val customBlockedKeywords: List<String> = listOf("format", "factory", "wipe"),

    // 5. Hidden Terminal & Tool Controls
    val enableFileOps: Boolean = true,
    val enableShellCommands: Boolean = true,
    val enableApkZipPdfOcr: Boolean = true,
    val commandTimeoutSec: Int = 15,

    // 6. Gemini Live Inspector & Voice Summary
    val liveInspectionEnabled: Boolean = true,
    val autoVoiceSummaryEnabled: Boolean = true,
    val showSubtleTerminalChip: Boolean = true,

    // 7. Task Execution Limits & Logs
    val maxStepsPerTask: Int = 12,
    val autoRetryOnError: Boolean = true,
    val keepTaskHistory: Boolean = true,

    // 8. Safe Trash & Undo Recovery
    val safeTrashEnabled: Boolean = true,
    val trashRetentionDays: Int = 7,

    // 9. Task Prompt & Output Style
    val outputStyle: TaskOutputStyle = TaskOutputStyle.BALANCED,
    val preferredLanguage: String = "Hinglish",
    val defaultFileExtension: String = ".md",
    val customSystemInstructions: String = "",

    // 10. Quick Task Macros & Saved Workflows
    val macros: List<TaskMacro> = defaultMacros()
) {
    fun effectiveBaseUrl(provider: TaskAiProvider = primaryProvider): String {
        return when (provider) {
            TaskAiProvider.CUSTOM -> customBaseUrl.trim().trimEnd('/')
            TaskAiProvider.ANTIGRAVITY_CLI -> agyBridgeUrl.trim().trimEnd('/').ifBlank { provider.defaultBaseUrl }
            else -> provider.defaultBaseUrl
        }
    }

    fun savedModelFor(provider: TaskAiProvider): String {
        val fromMap = savedModelsByProvider[provider.name]?.trim().orEmpty()
        if (fromMap.isNotBlank()) return fromMap
        return if (provider == primaryProvider) primaryModel.trim() else ""
    }

    fun withSavedModelFor(provider: TaskAiProvider, modelId: String, clearValidationFlag: Boolean = false): TaskAgentConfig {
        val trimmed = modelId.trim()
        val updatedMap = savedModelsByProvider.toMutableMap().apply {
            if (trimmed.isBlank()) remove(provider.name) else put(provider.name, trimmed)
        }
        val updatedValidation = if (clearValidationFlag) {
            needsValidationProviders - provider.name
        } else {
            needsValidationProviders
        }
        return if (provider == primaryProvider) {
            copy(
                primaryModel = trimmed,
                fastModel = trimmed,
                savedModelsByProvider = updatedMap,
                needsValidationProviders = updatedValidation
            )
        } else {
            copy(
                savedModelsByProvider = updatedMap,
                needsValidationProviders = updatedValidation
            )
        }
    }

    companion object {
        fun defaultMacros(): List<TaskMacro> = listOf(
            TaskMacro(
                id = "macro_dup_apk",
                title = "Duplicate APK Scan",
                prompt = "Mere storage mein duplicate APKs aur badi junk files scan karo aur exact size report do (kuch delete mat karna bina confirm kiye)."
            ),
            TaskMacro(
                id = "macro_downloads_audit",
                title = "Downloads Storage Audit",
                prompt = "Download folder list karo aur sabse badi files aur file types ka summary batao."
            ),
            TaskMacro(
                id = "macro_large_files",
                title = "Large Files (>50MB)",
                prompt = "50 MB se badi saari files scan karke path aur size ke saath list banao."
            ),
            TaskMacro(
                id = "macro_new_project",
                title = "Create VenomTasks Folder",
                prompt = "VenomTasks folder banao aur usmein README.md create karo aaj ke date ke saath."
            )
        )
    }
}

enum class TaskInputMode(val label: String, val placeholder: String) {
    ASK_OR_TASK("Ask / Task", "Ask anything, attach file, or run a task..."),
    GENERATE_IMAGE("Generate Image", "Describe the image to generate..."),
    GENERATE_VIDEO("Generate Video (Flow)", "Describe the video scene (Google Flow / Veo)...")
}

@Serializable
enum class TaskMediaType {
    IMAGE,
    VIDEO,
    PDF,
    FILE
}

@Serializable
enum class AgyWebSearchMode(val label: String) {
    AUTO("Auto"),
    ON("Web On"),
    OFF("Web Off");

    fun next(): AgyWebSearchMode = when (this) {
        AUTO -> ON
        ON -> OFF
        OFF -> AUTO
    }
}

@Serializable
data class AgySourceCitation(
    val index: Int,
    val title: String,
    val url: String,
    val siteName: String = "",
    val faviconUrl: String = ""
)

@Serializable
data class TaskMediaArtifact(
    val id: String,
    val displayName: String,
    val localPath: String,
    val mimeType: String,
    val mediaType: TaskMediaType,
    val sizeBytes: Long = 0L,
    val promptUsed: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val isUserUploaded: Boolean = false
)

@Serializable
enum class TaskMessageRole {
    USER,
    ASSISTANT,
    TOOL,
    INSPECTOR
}

@Serializable
data class TaskChatMessage(
    val id: String,
    val role: TaskMessageRole,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val providerLabel: String? = null,
    val toolName: String? = null,
    val isError: Boolean = false,
    val rawErrorDetails: String? = null,
    val isSafetyBlocked: Boolean = false,
    val artifacts: List<TaskMediaArtifact> = emptyList(),
    val previewUrl: String = "",
    val workedDurationSec: Int = 0,
    val isQueued: Boolean = false,
    val isCancelled: Boolean = false,
    val citations: List<AgySourceCitation> = emptyList()
)

@Serializable
data class AgySessionRecord(
    val id: String = java.util.UUID.randomUUID().toString(),
    val title: String = "New Chat",
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val workspaceDir: String = "",
    val modelId: String = "",
    val effort: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val messages: List<TaskChatMessage> = emptyList()
)

data class TaskAgentUiState(
    val config: TaskAgentConfig = TaskAgentConfig(),
    val messages: List<TaskChatMessage> = emptyList(),
    val isRunning: Boolean = false,
    val activeStepLabel: String? = null,
    val subtleTerminalChip: String? = null,
    val inputMode: TaskInputMode = TaskInputMode.ASK_OR_TASK,
    val pendingConfirmation: PendingDestructiveAction? = null,
    val hasPrimaryKey: Boolean = false,
    val hasFallbackKey: Boolean = false,
    val hasImageKey: Boolean = false,
    val hasVideoKey: Boolean = false,
    val primaryMaskedKey: String = "",
    val fallbackMaskedKey: String = "",
    val savedProviders: Set<TaskAiProvider> = emptySet(),
    val primaryKeyMismatchProvider: TaskAiProvider? = null,
    val fetchedModels: List<String> = emptyList(),
    val fetchedModelsAtMs: Long = 0L,
    val isFetchingModels: Boolean = false,
    val isTestingConnection: Boolean = false,
    val connectionStatusMessage: String? = null,
    val fetchedImageModels: List<String> = emptyList(),
    val fetchedVideoModels: List<String> = emptyList(),
    val isFetchingImageModels: Boolean = false,
    val isFetchingVideoModels: Boolean = false,
    val mediaStatusMessage: String? = null,
    val trashEntries: List<TrashEntry> = emptyList(),
    val agyBridgeStatus: AgyBridgeStatus = AgyBridgeStatus(),
    val isCheckingAgyBridge: Boolean = false,
    val codingMemories: List<CodingMemoryEntry> = emptyList(),
    val liveWorkSteps: List<LiveWorkStep> = emptyList(),
    val streamingPreviewText: String = "",
    val sessions: List<AgySessionRecord> = emptyList(),
    val activeSessionId: String = "default",
    val runningSessionIds: Set<String> = emptySet(),
    val runningSessionStartMs: Map<String, Long> = emptyMap(),
    val runningSessionStepLabels: Map<String, String> = emptyMap(),
    val isSilentReconnecting: Boolean = false,
    val sessionAuthState: AgySessionAuthState = AgySessionAuthState.BOOTING_WITH_SAVED_SESSION,
    val reconnectFailed: Boolean = false,
    val reconnectFailureReason: String = "",
    val quotaResetAtMs: Long = 0L,
    val lastErrorLog: String = ""
)

data class AgyModelInfo(
    val id: String,
    val displayName: String,
    val tier: String = "Standard"
)

data class AgyQuotaMetric(
    val label: String,
    val valueText: String,
    val percent: Int? = null,
    val isRemaining: Boolean? = null,
    val resetAt: String = "",
    val group: String = ""
)

data class LiveWorkStep(
    val id: String = java.util.UUID.randomUUID().toString(),
    val icon: String = "tool", // "think", "file", "edit", "read", "cmd", "search", "ok", "error", "tool"
    val title: String,
    val detail: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

data class AgyBridgeStatus(
    val bridgeOnline: Boolean = false,
    val agyInstalled: Boolean = false,
    val authenticated: Boolean = false,
    val accountEmail: String = "",
    val accountName: String = "",
    val accountPictureUrl: String = "",
    val accountPlan: String = "",
    val cliVersion: String = "",
    val quotaText: String = "",
    val quotaMetrics: List<AgyQuotaMetric> = emptyList(),
    val models: List<String> = emptyList(),
    val modelEntries: List<AgyModelInfo> = emptyList(),
    val agents: List<String> = emptyList(),
    val mcpServers: List<String> = emptyList(),
    val plugins: List<String> = emptyList(),
    val conversations: List<String> = emptyList(),
    val uptimeSec: Int = 0,
    val lastCheckedMs: Long = 0L,
    val errorMessage: String? = null
)
