package com.venomai.free.data.wakeword

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

enum class WakeSensitivity(val id: String, val label: String, val rmsThreshold: Int) {
    LOW("LOW", "Kam", 600),
    MEDIUM("MEDIUM", "Medium", 300),
    HIGH("HIGH", "Zyada", 120);

    companion object {
        fun fromId(id: String?): WakeSensitivity =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: MEDIUM
    }
}

enum class WakeWordListeningStatus(val label: String) {
    OFF("Off"),
    LOADING_MODEL("Loading Model"),
    LISTENING("Listening for 'Hey Venom'"),
    PAUSED_FOR_LIVE("Paused (Gemini Live Active)"),
    OFFLINE_COMMAND("Listening (Offline Command)"),
    TESTING("Test Mode — Say 'Hey Venom'"),
    ERROR("Error")
}

enum class VoskModelHealth(val label: String) {
    UNCHECKED("Not Checked"),
    DOWNLOADING("Downloading..."),
    EXTRACTING("Setting Up..."),
    READY("Model Ready"),
    MISSING("Model Missing"),
    CORRUPT("Model Corrupt / Incomplete")
}

data class WakeWordUiState(
    val listeningStatus: WakeWordListeningStatus = WakeWordListeningStatus.OFF,
    val modelHealth: VoskModelHealth = VoskModelHealth.UNCHECKED,
    val modelPath: String = "",
    val modelSource: String = "",
    val modelSizeMb: Double = 0.0,
    val modelMessage: String = "One-time 36 MB offline voice pack auto-downloads when you enable 'Hey Venom'.",
    val lastDetectedPhrase: String = "",
    val lastWakeAtMs: Long = 0L,
    val lastWakeMode: String = "",
    val lastOfflineCommandResult: String = "",
    val isTestingWakeWord: Boolean = false,
    val testStatusMessage: String = "",
    val downloadProgress: Int? = null
)

data class OfflineWakeCommand(
    val toolName: String,
    val argsMap: Map<String, Any>,
    val humanLabel: String
)

/**
 * Pure Kotlin constrained-grammar wake word matcher & false-trigger filter for "Hey Venom".
 * Uses Vosk constrained grammar with "[unk]" so TV/music/background chatter maps to "[unk]"
 * instead of false-triggering.
 */
object WakeWordMatcher {

    const val WAKE_PHRASE = "Hey Venom"
    const val DEFAULT_COOLDOWN_MS = 3000L
    const val POST_CLOSE_SUPPRESS_MS = 3000L

    /**
     * Constrained Vosk grammar JSON: limits decoder search space to wake phrase + close Indian-English
     * phonetic variants + "[unk]" catch-all for dramatically lower CPU/RAM and minimal false triggers.
     */
    const val CONSTRAINED_GRAMMAR_JSON =
        """["hey venom", "[unk]"]"""

    private val acceptedExactPhrases = setOf(
        "hey venom",
        "हे वेनम"
    )

    fun sensitivityToRmsThreshold(sensitivity: Float): Int {
        val clamped = sensitivity.coerceIn(0.4f, 0.7f)
        // 0.4 -> 720 (strictest), 0.5 -> 560 (default), 0.6 -> 400, 0.7 -> 260 (max)
        val t = ((clamped - 0.4f) / 0.3f).coerceIn(0f, 1f)
        return (720f - (460f * t)).toInt()
    }

    private val json = Json { ignoreUnknownKeys = true }


    private val LATIN_CLOSE_PHRASES = setOf(
        "sleep",
        "so jao",
        "band ho jao",
        "sleep mode",
        "chale jao",
        "band karo",
        "bye",
        "good night"
    )

    private val DEVANAGARI_CLOSE_PHRASES = setOf(
        "सो जाओ",
        "बंद हो जाओ",
        "चले जाओ",
        "बंद करो",
        "गुड नाइट"
    )

    /**
     * Matches explicit English, Hinglish, and Devanagari voice-close commands with
     * whole-word/phrase boundary normalization (never matches substrings inside unrelated words).
     */
    fun isVoiceCloseCommand(rawTranscript: String?): Boolean {
        if (rawTranscript.isNullOrBlank()) return false
        val cleanedDev = rawTranscript
            .replace(Regex("[.,!?;:\"'()\\-।]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        for (phrase in DEVANAGARI_CLOSE_PHRASES) {
            if (cleanedDev == phrase ||
                cleanedDev.startsWith("$phrase ") ||
                cleanedDev.endsWith(" $phrase") ||
                cleanedDev.contains(" $phrase ")
            ) {
                return true
            }
        }

        val norm = normalize(rawTranscript)
        if (norm.isBlank()) return false
        for (phrase in LATIN_CLOSE_PHRASES) {
            if (norm == phrase ||
                norm.startsWith("$phrase ") ||
                norm.endsWith(" $phrase") ||
                norm.contains(" $phrase ")
            ) {
                return true
            }
        }
        return false
    }

    fun extractTextFromVoskJson(voskJson: String, isPartial: Boolean): String {
        if (voskJson.isBlank()) return ""
        return runCatching {
            val obj = json.parseToJsonElement(voskJson).jsonObject
            val key = if (isPartial) "partial" else "text"
            obj[key]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        }.getOrDefault("")
    }

    /**
     * Extracts final recognized text and average word confidence from Vosk JSON (when setWords(true) is enabled).
     * Returns Pair(text, avgConfidence). If word array is absent, defaults confidence to 1.0f.
     */
    fun parseVoskResultWithConfidence(voskJson: String): Pair<String, Float> {
        if (voskJson.isBlank()) return "" to 0f
        return runCatching {
            val obj = json.parseToJsonElement(voskJson).jsonObject
            val text = obj["text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val resultArr = obj["result"]?.jsonArray
            val avgConf = if (resultArr != null && resultArr.isNotEmpty()) {
                val confs = resultArr.mapNotNull { elem ->
                    runCatching {
                        val w = elem.jsonObject["word"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        if (w == "[unk]" || w == "unk") null
                        else elem.jsonObject["conf"]?.jsonPrimitive?.doubleOrNull
                    }.getOrNull()
                }
                if (confs.isNotEmpty()) confs.average().toFloat() else 1.0f
            } else {
                1.0f
            }
            text to avgConf
        }.getOrDefault("" to 0f)
    }

    fun isExactHeyVenomTrigger(
        rawRecognizedText: String,
        avgConfidence: Float,
        minConfidence: Float = 0.45f
    ): Boolean {
        if (avgConfidence < minConfidence) return false
        return isWakePhraseMatch(rawRecognizedText)
    }

    /**
     * Evaluates recognized Vosk text against "Hey Venom" while rejecting "[unk]",
     * isolated "venom" (reduces TV/movie false triggers), and rapid duplicate triggers.
     */
    fun isWakePhraseMatch(rawRecognizedText: String): Boolean {
        val devClean = rawRecognizedText
            .replace(Regex("[.,!?;:\"'()\\-।]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (devClean == "हे वेनम") return true

        val normalized = normalize(rawRecognizedText)
        if (normalized.isEmpty()) return false
        val cleanedTokens = normalized.split(" ").filter { it.isNotBlank() && it != "[unk]" && it != "unk" }
        if (cleanedTokens.size != 2) return false
        val exact = cleanedTokens.joinToString(" ")
        return exact in acceptedExactPhrases
    }

    fun shouldTriggerWake(
        rawRecognizedText: String,
        nowMs: Long,
        lastTriggerAtMs: Long,
        cooldownMs: Long = DEFAULT_COOLDOWN_MS
    ): Boolean {
        if (lastTriggerAtMs > 0L && (nowMs - lastTriggerAtMs) < cooldownMs) return false
        return isWakePhraseMatch(rawRecognizedText)
    }

    private fun normalize(text: String): String {
        return text.lowercase()
            .replace(Regex("[^a-z0-9\\[\\]\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}

/**
 * Parses short offline voice commands spoken right after "Hey Venom" when internet is OFF,
 * mapping directly to existing on-device tools (zero internet required).
 */
object OfflineWakeCommandParser {

    fun parse(spokenText: String): OfflineWakeCommand? {
        val q = spokenText.lowercase().trim()
        if (q.isBlank() || q == "[unk]") return null

        return when {
            (q.contains("torch") || q.contains("flashlight") || q.contains("flash")) &&
                (q.contains("on") || q.contains("enable") || q.contains("start") || q.contains("chalu")) ->
                OfflineWakeCommand("set_torch", mapOf("enabled" to true), "Torch ON")

            (q.contains("torch") || q.contains("flashlight") || q.contains("flash")) &&
                (q.contains("off") || q.contains("disable") || q.contains("stop") || q.contains("band")) ->
                OfflineWakeCommand("set_torch", mapOf("enabled" to false), "Torch OFF")

            q.contains("battery") || q.contains("charge") ->
                OfflineWakeCommand("get_battery", emptyMap(), "Check Battery")

            q.contains("time") || q.contains("date") || q.contains("clock") ->
                OfflineWakeCommand("get_time", emptyMap(), "Check Time & Date")

            q.contains("mute") && !q.contains("unmute") ->
                OfflineWakeCommand("mute_on_off_tool", mapOf("muted" to true), "Mute Audio")

            q.contains("unmute") ->
                OfflineWakeCommand("mute_on_off_tool", mapOf("muted" to false), "Unmute Audio")

            q.contains("vibrate") ->
                OfflineWakeCommand("vibrate_mode_tool", mapOf("enabled" to true), "Vibrate Mode ON")

            q.contains("volume") && (q.contains("up") || q.contains("high") || q.contains("max") || q.contains("full")) ->
                OfflineWakeCommand("set_volume", mapOf("level" to 85), "Volume Up (85%)")

            q.contains("volume") && (q.contains("down") || q.contains("low") || q.contains("quiet")) ->
                OfflineWakeCommand("set_volume", mapOf("level" to 25), "Volume Down (25%)")

            q.contains("brightness") && (q.contains("up") || q.contains("high") || q.contains("full") || q.contains("max")) ->
                OfflineWakeCommand("set_brightness", mapOf("level" to 90), "Brightness High (90%)")

            q.contains("brightness") && (q.contains("down") || q.contains("low") || q.contains("dim")) ->
                OfflineWakeCommand("set_brightness", mapOf("level" to 25), "Brightness Low (25%)")

            q.contains("dark mode") && q.contains("off") ->
                OfflineWakeCommand("dark_mode_tool", mapOf("enabled" to false), "Dark Mode OFF")

            q.contains("dark mode") ->
                OfflineWakeCommand("dark_mode_tool", mapOf("enabled" to true), "Dark Mode ON")

            q.contains("reading mode") && q.contains("off") ->
                OfflineWakeCommand("reading_mode_tool", mapOf("enabled" to false), "Reading Mode OFF")

            q.contains("reading mode") ->
                OfflineWakeCommand("reading_mode_tool", mapOf("enabled" to true), "Reading Mode ON")

            q.contains("battery saver") ->
                OfflineWakeCommand("battery_saver_mode_tool", mapOf("enabled" to true), "Battery Saver")

            q.contains("wifi") || q.contains("wi fi") ->
                OfflineWakeCommand("get_wifi_status", emptyMap(), "Check Wi-Fi Status")

            q.contains("bluetooth") ->
                OfflineWakeCommand("get_bluetooth_status", emptyMap(), "Check Bluetooth Status")

            q.contains("silent") || q.contains("do not disturb") || q.contains("dnd") ->
                OfflineWakeCommand("set_dnd", mapOf("enabled" to true, "mode" to "priority"), "Do Not Disturb ON")

            else -> null
        }
    }
}
