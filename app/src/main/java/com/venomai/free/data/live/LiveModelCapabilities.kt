package com.venomai.free.data.live

/**
 * Pure-JVM capability contract for Gemini Live (BidiGenerateContent) models.
 * Zero Android imports so every rule is 100% unit-testable on the JVM.
 */
enum class LiveThinkingLevel(val wireValue: String, val label: String) {
    MINIMAL("MINIMAL", "Minimal"),
    LOW("LOW", "Low"),
    MEDIUM("MEDIUM", "Medium"),
    HIGH("HIGH", "High");

    companion object {
        /**
         * Safely parses a user-selected or stored thinking level.
         * Explicitly rejects unsupported values such as "XHIGH" or blank strings.
         */
        fun fromWireOrNull(raw: String?): LiveThinkingLevel? {
            val norm = raw?.trim()?.uppercase().orEmpty()
            if (norm.isEmpty() || norm == "DEFAULT" || norm == "FAST" || norm == "XHIGH") {
                return null
            }
            return entries.firstOrNull { it.wireValue == norm }
        }
    }
}

enum class ToolBehaviorMode {
    BLOCKING_ALLOWED,
    NON_BLOCKING_REQUIRED
}

data class LiveModelCapabilities(
    val modelId: String,
    val displayName: String,
    val isDefaultProduction: Boolean = false,
    val supportsNativeTelephonyVad: Boolean = true,
    val supportsClientContentModelRole: Boolean = false,
    val supportsInitialHistoryInClientContent: Boolean = false,
    val allowAffectiveDialog: Boolean = false,
    val allowedThinkingLevels: Set<LiveThinkingLevel> = emptySet(),
    val defaultThinkingLevel: LiveThinkingLevel? = null,
    val supportsThinkingBudget: Boolean = false,
    val requiresNonBlockingToolsWhenThinking: Boolean = false,
    val requiresNonBlockingToolsAlways: Boolean = false,
    val supportsProactiveVideo: Boolean = false,
    val supportsContextUpdate: Boolean = false,
    val tracksInteractionStatus: Boolean = false,
    val supportsFullDuplexVision1Fps: Boolean = false,
    val optimizedForEnglishOnly: Boolean = false,
    val supportedLanguagesSummary: String = "Multilingual native audio"
) {
    companion object {
        const val DEFAULT_PRODUCTION_MODEL_ID = "gemini-live-1"
        const val MODEL_GEMINI_4_LIVE = "gemini-4-live"
        const val MODEL_GEMINI_LIVE_DUPLEX_1 = "gemini-live-duplex-1"
        const val MODEL_GEMINI_3_8_LIVE = "gemini-3.8-live"
        const val MODEL_GEMINI_3_8_EXTENDED = "gemini-3.8-live-extended-thinking"

        private val GEMINI_LIVE_1 = LiveModelCapabilities(
            modelId = DEFAULT_PRODUCTION_MODEL_ID,
            displayName = "Gemini Live 1",
            isDefaultProduction = true,
            supportsNativeTelephonyVad = true,
            supportsClientContentModelRole = false,
            supportsInitialHistoryInClientContent = false,
            allowAffectiveDialog = false,
            allowedThinkingLevels = emptySet(),
            defaultThinkingLevel = null,
            supportsThinkingBudget = false,
            requiresNonBlockingToolsWhenThinking = false,
            requiresNonBlockingToolsAlways = false,
            supportsProactiveVideo = false,
            supportsContextUpdate = false,
            tracksInteractionStatus = false,
            supportsFullDuplexVision1Fps = false,
            optimizedForEnglishOnly = false,
            supportedLanguagesSummary = "70+ languages (Hindi, Hinglish, English & more)"
        )

        private val GEMINI_4_LIVE = LiveModelCapabilities(
            modelId = MODEL_GEMINI_4_LIVE,
            displayName = "Gemini 4 Live",
            isDefaultProduction = false,
            supportsNativeTelephonyVad = true,
            supportsClientContentModelRole = false,
            supportsInitialHistoryInClientContent = false,
            allowAffectiveDialog = false,
            allowedThinkingLevels = setOf(
                LiveThinkingLevel.MINIMAL,
                LiveThinkingLevel.LOW,
                LiveThinkingLevel.MEDIUM,
                LiveThinkingLevel.HIGH
            ),
            defaultThinkingLevel = null, // Fast default mode omits thinkingLevel
            supportsThinkingBudget = false, // Never send thinking_budget or XHIGH
            requiresNonBlockingToolsWhenThinking = true,
            requiresNonBlockingToolsAlways = false,
            supportsProactiveVideo = true,
            supportsContextUpdate = true,
            tracksInteractionStatus = true,
            supportsFullDuplexVision1Fps = true,
            optimizedForEnglishOnly = false,
            supportedLanguagesSummary = "Multilingual fast native audio + deeper thinking & context updates"
        )

        private val GEMINI_LIVE_DUPLEX_1 = LiveModelCapabilities(
            modelId = MODEL_GEMINI_LIVE_DUPLEX_1,
            displayName = "Gemini Live Duplex 1",
            isDefaultProduction = false,
            supportsNativeTelephonyVad = true,
            supportsClientContentModelRole = false,
            supportsInitialHistoryInClientContent = false,
            allowAffectiveDialog = false,
            allowedThinkingLevels = emptySet(),
            defaultThinkingLevel = null,
            supportsThinkingBudget = false,
            requiresNonBlockingToolsWhenThinking = false,
            requiresNonBlockingToolsAlways = false,
            supportsProactiveVideo = false,
            supportsContextUpdate = false,
            tracksInteractionStatus = false,
            supportsFullDuplexVision1Fps = true,
            optimizedForEnglishOnly = true,
            supportedLanguagesSummary = "Optimized for English + preset voices with 1 FPS live vision (use Gemini Live 1 for 70+ languages)"
        )

        private val GEMINI_3_8_LIVE = LiveModelCapabilities(
            modelId = MODEL_GEMINI_3_8_LIVE,
            displayName = "Gemini 3.8 Live",
            isDefaultProduction = false,
            supportsNativeTelephonyVad = true,
            supportsClientContentModelRole = false,
            supportsInitialHistoryInClientContent = false,
            allowAffectiveDialog = false,
            allowedThinkingLevels = emptySet(),
            defaultThinkingLevel = null, // Omit thinkingConfig completely to prevent 1007 errors
            supportsThinkingBudget = false,
            requiresNonBlockingToolsWhenThinking = false,
            requiresNonBlockingToolsAlways = false,
            supportsProactiveVideo = false,
            supportsContextUpdate = false,
            tracksInteractionStatus = false,
            supportsFullDuplexVision1Fps = false,
            optimizedForEnglishOnly = false,
            supportedLanguagesSummary = "Low-latency multilingual dialogue"
        )

        private val GEMINI_3_8_EXTENDED = LiveModelCapabilities(
            modelId = MODEL_GEMINI_3_8_EXTENDED,
            displayName = "Gemini 3.8 Live Extended Thinking",
            isDefaultProduction = false,
            supportsNativeTelephonyVad = true,
            supportsClientContentModelRole = false,
            supportsInitialHistoryInClientContent = false,
            allowAffectiveDialog = false,
            allowedThinkingLevels = setOf(
                LiveThinkingLevel.LOW,
                LiveThinkingLevel.MEDIUM,
                LiveThinkingLevel.HIGH
            ), // MINIMAL is explicitly rejected with 1007 on extended-thinking
            defaultThinkingLevel = LiveThinkingLevel.LOW,
            supportsThinkingBudget = false,
            requiresNonBlockingToolsWhenThinking = true,
            requiresNonBlockingToolsAlways = true,
            supportsProactiveVideo = false,
            supportsContextUpdate = false,
            tracksInteractionStatus = true,
            supportsFullDuplexVision1Fps = false,
            optimizedForEnglishOnly = false,
            supportedLanguagesSummary = "Extended background reasoning with non-blocking tools"
        )

        val ALL_FIVE_MODELS: List<LiveModelCapabilities> = listOf(
            GEMINI_LIVE_1,
            GEMINI_4_LIVE,
            GEMINI_LIVE_DUPLEX_1,
            GEMINI_3_8_LIVE,
            GEMINI_3_8_EXTENDED
        )

        fun normalizeModelId(raw: String?): String =
            raw?.removePrefix("models/")?.trim()?.lowercase().orEmpty()

        fun resolve(modelId: String?): LiveModelCapabilities {
            val norm = normalizeModelId(modelId)
            return when {
                norm.isEmpty() || norm == DEFAULT_PRODUCTION_MODEL_ID -> GEMINI_LIVE_1
                norm == MODEL_GEMINI_4_LIVE || norm.startsWith("gemini-4-live") -> GEMINI_4_LIVE
                norm == MODEL_GEMINI_LIVE_DUPLEX_1 || norm.startsWith("gemini-live-duplex-") -> GEMINI_LIVE_DUPLEX_1
                norm == MODEL_GEMINI_3_8_EXTENDED || norm.contains("extended-thinking") -> GEMINI_3_8_EXTENDED
                norm == MODEL_GEMINI_3_8_LIVE || norm.startsWith("gemini-3.8-live") -> GEMINI_3_8_LIVE
                else -> LiveModelCapabilities(
                    modelId = norm,
                    displayName = norm,
                    isDefaultProduction = false,
                    supportsNativeTelephonyVad = norm.startsWith("gemini-live-"),
                    supportsClientContentModelRole = false,
                    supportsInitialHistoryInClientContent = false,
                    allowAffectiveDialog = false,
                    allowedThinkingLevels = emptySet(),
                    defaultThinkingLevel = null,
                    supportsThinkingBudget = norm.contains("2.5-flash-native-audio"),
                    requiresNonBlockingToolsWhenThinking = false,
                    requiresNonBlockingToolsAlways = false,
                    supportsProactiveVideo = false,
                    supportsContextUpdate = false,
                    tracksInteractionStatus = false,
                    supportsFullDuplexVision1Fps = false,
                    optimizedForEnglishOnly = false,
                    supportedLanguagesSummary = "Custom Gemini Live model"
                )
            }
        }

        fun resolveThinkingLevel(
            modelId: String?,
            requestedLevel: LiveThinkingLevel? = null
        ): LiveThinkingLevel? {
            val caps = resolve(modelId)
            if (caps.allowedThinkingLevels.isEmpty()) return null
            if (requestedLevel != null && requestedLevel in caps.allowedThinkingLevels) {
                return requestedLevel
            }
            // Fast default mode for gemini-4-live omits thinkingLevel when requestedLevel is null or unsupported.
            // Extended-thinking always falls back to LOW (never MINIMAL).
            return caps.defaultThinkingLevel
        }

        fun resolveThinkingConfigMap(
            modelId: String?,
            requestedLevel: LiveThinkingLevel? = null
        ): Map<String, Any>? {
            val norm = normalizeModelId(modelId)
            // Legacy preview compatibility preserved for existing callers/tests.
            if (norm.contains("2.5-flash-native-audio")) {
                return mapOf("thinkingBudget" to 0)
            }
            if (norm.contains("3.1-flash-live")) {
                return mapOf("thinkingLevel" to LiveThinkingLevel.MINIMAL.wireValue)
            }
            val level = resolveThinkingLevel(norm, requestedLevel) ?: return null
            return mapOf("thinkingLevel" to level.wireValue)
        }

        fun toolBehaviorMode(
            modelId: String?,
            requestedLevel: LiveThinkingLevel? = null
        ): ToolBehaviorMode {
            val caps = resolve(modelId)
            if (caps.requiresNonBlockingToolsAlways) {
                return ToolBehaviorMode.NON_BLOCKING_REQUIRED
            }
            if (caps.requiresNonBlockingToolsWhenThinking) {
                val activeLevel = resolveThinkingLevel(modelId, requestedLevel)
                if (activeLevel != null && activeLevel != LiveThinkingLevel.MINIMAL) {
                    return ToolBehaviorMode.NON_BLOCKING_REQUIRED
                }
            }
            return ToolBehaviorMode.BLOCKING_ALLOWED
        }

        fun requiresNonBlockingTools(
            modelId: String?,
            requestedLevel: LiveThinkingLevel? = null
        ): Boolean = toolBehaviorMode(modelId, requestedLevel) == ToolBehaviorMode.NON_BLOCKING_REQUIRED

        fun shouldIncludeAffectiveDialog(@Suppress("UNUSED_PARAMETER") modelId: String?): Boolean = false

        fun shouldSendClientVadOverrides(
            modelId: String?,
            explicitUserAdvancedOverride: Boolean = false,
            compatSetupMode: Boolean = false
        ): Boolean {
            if (compatSetupMode) return false
            val caps = resolve(modelId)
            return if (caps.supportsNativeTelephonyVad) explicitUserAdvancedOverride else true
        }

        fun sanitizeClientContentRole(modelId: String?, requestedRole: String): String {
            val caps = resolve(modelId)
            return if (caps.supportsClientContentModelRole && requestedRole.equals("model", ignoreCase = true)) {
                "model"
            } else {
                "user"
            }
        }

        fun shouldAllowInitialHistoryInClientContent(modelId: String?): Boolean =
            resolve(modelId).supportsInitialHistoryInClientContent

        fun shouldIncludeProactiveVideo(
            modelId: String?,
            cameraOrScreenFeedActive: Boolean,
            compatSetupMode: Boolean = false
        ): Boolean = !compatSetupMode && cameraOrScreenFeedActive && resolve(modelId).supportsProactiveVideo

        fun shouldSendContextUpdate(modelId: String?, compatSetupMode: Boolean = false): Boolean =
            !compatSetupMode && resolve(modelId).supportsContextUpdate

        fun shouldTrackInteractionStatus(modelId: String?): Boolean =
            resolve(modelId).tracksInteractionStatus

        /**
         * Returns true while a server-side interaction / background non-blocking tool is still active.
         */
        fun isInteractionInProgress(status: String?): Boolean {
            val norm = status?.trim()?.uppercase().orEmpty()
            if (norm.isEmpty()) return false
            return norm in setOf(
                "IN_PROGRESS",
                "RUNNING",
                "THINKING",
                "TOOL_CALL_IN_PROGRESS",
                "AWAITING_TOOL_RESPONSE",
                "PENDING",
                "PROCESSING"
            )
        }

        fun isInteractionDone(status: String?): Boolean {
            val norm = status?.trim()?.uppercase().orEmpty()
            if (norm.isEmpty()) return true
            return !isInteractionInProgress(norm)
        }

        /**
         * Computes how many 40ms silence frames Client-Side Hybrid VAD waits after user speech
         * drops below the adaptive floor before emitting audioStreamEnd to flush the turn.
         */
        fun computeHybridEndHangFrames(
            frameDurationMs: Int = 40,
            userVadSilenceMs: Int = 400
        ): Int {
            val safeFrameMs = frameDurationMs.coerceIn(10, 100)
            val calibratedMs = userVadSilenceMs.coerceIn(320, 640)
            return (calibratedMs / safeFrameMs).coerceIn(6, 16)
        }
    }
}
