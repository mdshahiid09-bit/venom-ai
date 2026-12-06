package com.venomai.free.data.model

import kotlinx.serialization.Serializable

enum class LiveConnectionState {
    IDLE,
    CONNECTING,
    LISTENING,
    SPEAKING,
    ERROR
}

enum class TranscriptRole {
    USER,
    VENOM
}

@Serializable
data class TranscriptMessage(
    val id: String,
    val role: TranscriptRole,
    val text: String,
    val timestampMs: Long,
    val isFinal: Boolean = true
)

data class VenomSettings(
    val apiKey: String = "",
    val modelId: String = "gemini-3.8-live",
    val voiceName: String = "Fenrir",
    val languageCode: String = "en-US",
    val systemInstruction: String = DEFAULT_SYSTEM_INSTRUCTION,
    val bargeInEnabled: Boolean = true
) {
    val hasApiKey: Boolean
        get() = apiKey.isNotBlank()

    companion object {
        const val DEFAULT_SYSTEM_INSTRUCTION =
            "You are Venom Ai, an ultra-responsive, intelligent personal voice assistant inspired by JARVIS. " +
            "Respond clearly, concisely, and naturally in spoken conversation. Be helpful, accurate, and composed."
    }
}

data class VoiceOption(
    val id: String,
    val label: String,
    val profile: String
)

data class ModelOption(
    val id: String,
    val label: String,
    val subtitle: String
)

data class LocaleOption(
    val code: String,
    val label: String
)

object VenomPresets {
    val models = listOf(
        ModelOption(
            id = "gemini-3.8-live",
            label = "Gemini 3.8 Live",
            subtitle = "Default low-latency native audio model"
        ),
        ModelOption(
            id = "gemini-3.8-live-extended-thinking",
            label = "Gemini 3.8 Live Thinking",
            subtitle = "Extended background reasoning for complex tasks"
        ),
        ModelOption(
            id = "gemini-4-live",
            label = "Gemini 4 Live",
            subtitle = "Next-generation multimodal live audio"
        )
    )

    val voices = listOf(
        VoiceOption("Fenrir", "Fenrir", "Deep, composed, tactical"),
        VoiceOption("Kore", "Kore", "Clear, crisp, balanced"),
        VoiceOption("Zephyr", "Zephyr", "Bright, smooth, natural"),
        VoiceOption("Puck", "Puck", "Energetic, conversational"),
        VoiceOption("Charon", "Charon", "Calm, authoritative"),
        VoiceOption("Aoede", "Aoede", "Warm, expressive")
    )

    val locales = listOf(
        LocaleOption("en-US", "English (United States)"),
        LocaleOption("en-IN", "English (India)"),
        LocaleOption("en-GB", "English (United Kingdom)"),
        LocaleOption("en-AU", "English (Australia)")
    )
}

data class LiveTelemetry(
    val handshakeLatencyMs: Long = 0L,
    val inputSampleRateHz: Int = 16000,
    val outputSampleRateHz: Int = 24000,
    val packetsSent: Long = 0L,
    val packetsReceived: Long = 0L,
    val sessionStartedAtMs: Long? = null,
    val aecActive: Boolean = false,
    val nsActive: Boolean = false
)

data class GitHubReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseTitle: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val htmlUrl: String,
    val publishedAt: String
)

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val currentVersion: String) : UpdateUiState
    data class UpdateRequired(
        val currentVersion: String,
        val release: GitHubReleaseInfo,
        val isDownloading: Boolean = false,
        val progressPercent: Int = 0,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = release.apkSizeBytes,
        val speedBytesPerSec: Long = 0L,
        val downloadedApkPath: String? = null,
        val errorMessage: String? = null
    ) : UpdateUiState
    data class CheckError(val message: String) : UpdateUiState
}

enum class MainTab {
    HOME,
    CHAT
}

sealed interface AppScreen {
    data object Splash : AppScreen
    data object Main : AppScreen
    data object Settings : AppScreen
    data object MenuHub : AppScreen
}

data class VenomUiState(
    val currentScreen: AppScreen = AppScreen.Splash,
    val activeTab: MainTab = MainTab.HOME,
    val settings: VenomSettings = VenomSettings(),
    val connectionState: LiveConnectionState = LiveConnectionState.IDLE,
    val statusMessage: String = "Tap the mic to awaken Venom Ai",
    val errorBanner: String? = null,
    val inputAmplitude: Float = 0f,
    val outputAmplitude: Float = 0f,
    val transcripts: List<TranscriptMessage> = emptyList(),
    val liveInputPreview: String = "",
    val liveOutputPreview: String = "",
    val telemetry: LiveTelemetry = LiveTelemetry(),
    val updateState: UpdateUiState = UpdateUiState.Idle,
    val showApiKeyMissingDialog: Boolean = false,
    val showClearChatDialog: Boolean = false,
    val showResetSettingsDialog: Boolean = false,
    val showInstallPermissionDialog: Boolean = false,
    val snackbarMessage: String? = null
)
