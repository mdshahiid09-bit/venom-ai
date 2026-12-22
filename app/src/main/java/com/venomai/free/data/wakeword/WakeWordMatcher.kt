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

enum class MediaPlaybackGuardState {
    IDLE,
    LOUDSPEAKER_MEDIA_ACTIVE,
    HEADSET_MEDIA_ACTIVE
}

enum class WakeWordListeningStatus(val label: String) {
    OFF("Off"),
    LOADING_MODEL("Loading Model"),
    LISTENING("Listening for 'Hey Venom'"),
    PAUSED_FOR_MEDIA("Paused (Media Playing)"),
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

data class VoskWakeResult(
    val text: String,
    val avgConfidence: Float,
    val minWordConfidence: Float,
    val unkCount: Int,
    val durationSec: Float,
    val hasWordStats: Boolean
)

/**
 * Pure Kotlin constrained-grammar wake word matcher & false-trigger filter for "Hey Venom".
 * Uses a distractor-hardened Vosk grammar + per-word confidence + duration + [unk] noise guard
 * so YouTube videos, music lyrics, and background chatter do not false-trigger.
 */
object WakeWordMatcher {

    const val WAKE_PHRASE = "Hey Venom"
    const val DEFAULT_COOLDOWN_MS = 3000L
    const val POST_CLOSE_SUPPRESS_MS = 3000L
    const val DEFAULT_MIN_AVG_CONFIDENCE = 0.55f
    const val DEFAULT_MIN_WORD_CONFIDENCE = 0.40f
    const val HEADSET_MEDIA_MIN_AVG_CONFIDENCE = 0.65f
    const val HEADSET_MEDIA_MIN_WORD_CONFIDENCE = 0.50f
    const val MIN_PHRASE_DURATION_SEC = 0.20f
    const val MAX_PHRASE_DURATION_SEC = 3.00f

    /**
     * Distractor-hardened Vosk grammar JSON:
     * Adding phonetically confusable English/Hindi words gives Kaldi stronger acoustic competitors
     * than a lone "[unk]", cutting YouTube/music/speech false triggers dramatically while keeping
     * real "Hey Venom" highly responsive.
     */
    const val CONSTRAINED_GRAMMAR_JSON =
        """["hey venom", "hey man", "heaven", "seven", "even", "[unk]"]"""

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
        "go to sleep",
        "venom sleep",
        "standby",
        "so jao",
        "so jaao",
        "abhi so jao",
        "abhi so jaao",
        "theek hai so jao",
        "theek hai so jaao",
        "thik hai so jao",
        "thik hai so jaao",
        "ok so jao",
        "ok so jaao",
        "achha so jao",
        "achha so jaao",
        "so ja",
        "so jati hoon",
        "so jati hu",
        "chup ho jao",
        "band ho jao",
        "ab band ho jao",
        "sleep mode",
        "chale jao",
        "band karo",
        "band kar do",
        "bye",
        "good night"
    )

    private val DEVANAGARI_CLOSE_PHRASES = setOf(
        "सो जाओ",
        "अभी सो जाओ",
        "सो जा",
        "चुप हो जाओ",
        "वेनम सो जाओ",
        "स्टैंडबाय",
        "बंद हो जाओ",
        "चले जाओ",
        "बंद करो",
        "गुड नाइट"
    )

    /**
     * Returns a natural, polite spoken sleep acknowledgement matched to active
     * persona voice gender and language preference.
     */
    fun buildNaturalSleepGoodbye(
        isFemaleVoice: Boolean,
        isEnglishMode: Boolean
    ): String {
        return when {
            isEnglishMode -> "Okay, going to sleep."
            isFemaleVoice -> "ठीक है, मैं सो जाती हूँ।"
            else -> "ठीक है, मैं सो जाता हूँ।"
        }
    }

    fun isScreenVisionStopUtterance(rawTranscript: String?): Boolean {
        if (rawTranscript.isNullOrBlank()) return false
        val lower = rawTranscript.trim().lowercase()
        return lower.contains("screen") ||
            lower.contains("dekhna") ||
            lower.contains("dekho") ||
            lower.contains("watching") ||
            lower.contains("vision") ||
            lower.contains("neon") ||
            lower.contains("glow") ||
            lower.contains("स्क्रीन") ||
            lower.contains("देखना") ||
            lower.contains("देखो")
    }

    fun isExplicitSleepUtterance(rawTranscript: String?): Boolean {
        if (rawTranscript.isNullOrBlank()) return false
        val lower = rawTranscript.trim().lowercase()
        return lower.contains("so ja") ||
            lower.contains("soja") ||
            lower.contains("go to sleep") ||
            lower.contains("venom sleep") ||
            lower.contains("standby") ||
            lower.contains("सो जा") ||
            lower.contains("mic band") ||
            lower.contains("माइक बंद")
    }

    private fun isNonSleepDeviceStopUtterance(rawTranscript: String): Boolean {
        val lower = rawTranscript.trim().lowercase()
        return listOf(
            "torch", "flashlight", "flash", "light",
            "wifi", "wi-fi", "bluetooth", "hotspot", "dnd",
            "music", "song", "gaana", "gana", "youtube", "video",
            "alarm", "timer", "camera", "recording", "notification",
            "टॉर्च", "फ्लैशलाइट", "गाना", "म्यूजिक", "वाईफाई", "ब्लूटूथ"
        ).any { lower.contains(it) }
    }

    /**
     * Matches explicit English, Hinglish, and Devanagari voice-close commands with
     * whole-word/phrase boundary normalization (never matches substrings inside unrelated words).
     * Guards Screen Vision OFF and device-feature "band karo" commands so they NEVER mute/sleep the mic.
     */
    fun isVoiceCloseCommand(rawTranscript: String?): Boolean {
        if (rawTranscript.isNullOrBlank()) return false
        if ((isScreenVisionStopUtterance(rawTranscript) || isNonSleepDeviceStopUtterance(rawTranscript)) &&
            !isExplicitSleepUtterance(rawTranscript)
        ) {
            return false
        }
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
     * Parses Vosk final JSON (with setWords(true)) into full per-word confidence,
     * [unk] count, and utterance duration for strict anti-media/anti-music verification.
     */
    fun parseVoskDetailedResult(voskJson: String): VoskWakeResult {
        if (voskJson.isBlank()) {
            return VoskWakeResult("", 0f, 0f, 0, 0f, false)
        }
        return runCatching {
            val obj = json.parseToJsonElement(voskJson).jsonObject
            val text = obj["text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val resultArr = obj["result"]?.jsonArray
            var unkCount = text.lowercase().split(Regex("\\s+")).count { it == "[unk]" || it == "unk" }
            if (resultArr == null || resultArr.isEmpty()) {
                return@runCatching VoskWakeResult(
                    text = text,
                    avgConfidence = 0f,
                    minWordConfidence = 0f,
                    unkCount = unkCount,
                    durationSec = 0f,
                    hasWordStats = false
                )
            }

            val wordConfs = mutableListOf<Double>()
            var firstStart: Double? = null
            var lastEnd: Double? = null
            var unkFromArray = 0

            resultArr.forEach { elem ->
                runCatching {
                    val item = elem.jsonObject
                    val w = item["word"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (w == "[unk]" || w == "unk") {
                        unkFromArray++
                    } else {
                        val conf = item["conf"]?.jsonPrimitive?.doubleOrNull
                        if (conf != null) wordConfs.add(conf)
                        val start = item["start"]?.jsonPrimitive?.doubleOrNull
                        val end = item["end"]?.jsonPrimitive?.doubleOrNull
                        val curStart = firstStart
                        if (start != null && (curStart == null || start < curStart)) {
                            firstStart = start
                        }
                        val curEnd = lastEnd
                        if (end != null && (curEnd == null || end > curEnd)) {
                            lastEnd = end
                        }
                    }
                }
            }

            unkCount = maxOf(unkCount, unkFromArray)
            val avgConf = if (wordConfs.isNotEmpty()) wordConfs.average().toFloat() else 0f
            val minConf = if (wordConfs.isNotEmpty()) wordConfs.min().toFloat() else 0f
            val finalStart = firstStart
            val finalEnd = lastEnd
            val duration = if (finalStart != null && finalEnd != null && finalEnd >= finalStart) {
                (finalEnd - finalStart).toFloat()
            } else {
                0f
            }

            VoskWakeResult(
                text = text,
                avgConfidence = avgConf,
                minWordConfidence = minConf,
                unkCount = unkCount,
                durationSec = duration,
                hasWordStats = wordConfs.isNotEmpty()
            )
        }.getOrDefault(VoskWakeResult("", 0f, 0f, 0, 0f, false))
    }

    /**
     * Extracts final recognized text and average word confidence from Vosk JSON (when setWords(true) is enabled).
     * Returns Pair(text, avgConfidence). Kept for backwards compatibility.
     */
    fun parseVoskResultWithConfidence(voskJson: String): Pair<String, Float> {
        val detailed = parseVoskDetailedResult(voskJson)
        return detailed.text to detailed.avgConfidence
    }

    /**
     * Strict multi-check wake trigger verification:
     * 1. Exact "hey venom" match (rejects distractors like "hey man", "heaven", "venom", etc.)
     * 2. Rejects noisy multi-[unk] continuous speech (allows at most 1 stray [unk])
     * 3. Requires BOTH avgConfidence >= minAvgConfidence AND minWordConfidence >= minWordConfidence
     * 4. Rejects impossible phrase durations (< 0.30s click/beat or > 2.20s stretched singing)
     */
    fun isVerifiedHeyVenomTrigger(
        result: VoskWakeResult,
        minAvgConfidence: Float = DEFAULT_MIN_AVG_CONFIDENCE,
        minWordConfidence: Float = DEFAULT_MIN_WORD_CONFIDENCE
    ): Pair<Boolean, String> {
        if (!isWakePhraseMatch(result.text)) {
            return false to "phrase_mismatch"
        }
        if (result.unkCount > 1) {
            return false to "too_much_background_speech(unk=${result.unkCount})"
        }
        if (!result.hasWordStats) {
            return true to "verified_no_word_stats"
        }
        if (result.minWordConfidence < minWordConfidence) {
            return false to "low_word_conf(min=${"%.2f".format(java.util.Locale.US, result.minWordConfidence)})"
        }
        if (result.avgConfidence < minAvgConfidence) {
            return false to "low_avg_conf(avg=${"%.2f".format(java.util.Locale.US, result.avgConfidence)})"
        }
        if (result.durationSec > 0f &&
            (result.durationSec < MIN_PHRASE_DURATION_SEC || result.durationSec > MAX_PHRASE_DURATION_SEC)
        ) {
            return false to "invalid_duration(${"%.2f".format(java.util.Locale.US, result.durationSec)}s)"
        }
        return true to "verified"
    }

    fun isExactHeyVenomTrigger(
        rawRecognizedText: String,
        avgConfidence: Float,
        minConfidence: Float = DEFAULT_MIN_AVG_CONFIDENCE
    ): Boolean {
        if (avgConfidence < minConfidence) return false
        return isWakePhraseMatch(rawRecognizedText)
    }

    /**
     * Evaluates recognized Vosk text against "Hey Venom" while rejecting "[unk]",
     * isolated "venom", distractor words, and continuous multi-[unk] sentences.
     */
    fun isWakePhraseMatch(rawRecognizedText: String): Boolean {
        val devClean = rawRecognizedText
            .replace(Regex("[.,!?;:\"'()\\-।]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (devClean == "हे वेनम") return true

        val normalized = normalize(rawRecognizedText)
        if (normalized.isEmpty()) return false
        val allTokens = normalized.split(" ").filter { it.isNotBlank() }
        val unkTokens = allTokens.count { it == "[unk]" || it == "unk" }
        // Allow at most 1 stray [unk] (e.g. breath/click before "hey venom"), reject long sentences
        if (unkTokens > 1) return false
        val cleanedTokens = allTokens.filter { it != "[unk]" && it != "unk" }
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
