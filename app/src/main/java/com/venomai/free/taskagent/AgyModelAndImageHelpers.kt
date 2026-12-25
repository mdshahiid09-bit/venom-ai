package com.venomai.free.taskagent

import java.util.Locale

/**
 * Pure, unit-testable helpers for:
 * 1. Dynamic base-model family deduplication/grouping from real `agy` CLI models.
 *    Effort variants (`low`, `medium`, `high`, `xhigh`) collapse into 1 base model row
 *    so `2` families x `4` variants reports `2 available` (never `8 available`).
 * 2. Real image-generation placeholder card state transitions driven strictly by
 *    real `agy` step timestamps and verified on-disk image artifacts (ZERO fake %).
 */
data class AgyBaseModelOption(
    val familyKey: String,
    val displayName: String,
    val representativeModelId: String,
    val variantIds: List<String>,
    val supportedEfforts: List<String>
)

enum class AgyImageCardPhase {
    GENERATING,
    COMPLETED
}

data class AgyImageCardState(
    val phase: AgyImageCardPhase,
    val startedAtMs: Long,
    val statusLabel: String,
    val completedArtifact: TaskMediaArtifact? = null
)

object AgyModelAndImageHelpers {

    private val EFFORT_SUFFIX_RX = Regex("[-_ ](none|low|medium|high|xhigh)$", RegexOption.IGNORE_CASE)
    private val EFFORT_ORDER = listOf("none", "low", "medium", "high", "xhigh")

    /**
     * Extracts a normalized base model key from ANY real `agy` model ID
     * (never hardcoded to specific model names).
     */
    fun extractBaseModelKey(rawModelId: String?): String {
        val clean = AgySelectionAndDedupeHelpers.sanitizeModelId(rawModelId)
        if (clean.isBlank()) return ""
        return clean.replace(EFFORT_SUFFIX_RX, "").trim().lowercase(Locale.ROOT)
    }

    /**
     * Formats a clean human-readable display name from ANY real `agy` base model key.
     */
    fun formatBaseModelDisplayName(baseKey: String): String {
        val clean = baseKey
            .removePrefix("models/")
            .replace('-', ' ')
            .replace('_', ' ')
            .trim()
        if (clean.isBlank()) return baseKey
        return clean.split(Regex("\\s+")).joinToString(" ") { word ->
            when {
                word.all { it.isDigit() } -> word
                word.length <= 2 && word.all { it.isLetter() } -> word.uppercase(Locale.ROOT)
                else -> word.replaceFirstChar { it.titlecase(Locale.ROOT) }
            }
        }
    }

    /**
     * Dynamically groups ALL real discovered `agy` models into deduplicated base model rows.
     * Example: 4 `gemini-helium-*` + 4 `gemini-4-hydrogen-*` -> 2 `AgyBaseModelOption` rows.
     */
    fun groupRealModelsByBase(
        discoveredModels: List<String>,
        activeModel: String?,
        preferredEffort: String?
    ): List<AgyBaseModelOption> {
        val allReal = AgySelectionAndDedupeHelpers.resolveRealAvailableModels(discoveredModels, activeModel)
        if (allReal.isEmpty()) return emptyList()

        val prefEff = AgySelectionAndDedupeHelpers.normalizeEffort(preferredEffort)
        val grouped = LinkedHashMap<String, MutableList<String>>()
        allReal.forEach { id ->
            val key = extractBaseModelKey(id)
            if (key.isNotBlank()) {
                grouped.getOrPut(key) { mutableListOf() }.add(id)
            }
        }

        return grouped.entries.map { (key, variants) ->
            val uniqueVariants = variants.distinctBy { it.lowercase(Locale.ROOT) }
            val efforts = uniqueVariants
                .mapNotNull { AgySelectionAndDedupeHelpers.extractEmbeddedEffort(it) }
                .distinct()
                .sortedBy { EFFORT_ORDER.indexOf(it).takeIf { i -> i >= 0 } ?: 99 }

            val matchingPref = uniqueVariants.firstOrNull {
                AgySelectionAndDedupeHelpers.extractEmbeddedEffort(it)?.equals(prefEff, ignoreCase = true) == true
            }
            val matchingActive = if (!activeModel.isNullOrBlank()) {
                val cleanAct = AgySelectionAndDedupeHelpers.sanitizeModelId(activeModel)
                uniqueVariants.firstOrNull { it.equals(cleanAct, ignoreCase = true) }
            } else null

            val chosen = matchingActive ?: matchingPref ?: uniqueVariants.first()
            AgyBaseModelOption(
                familyKey = key,
                displayName = formatBaseModelDisplayName(key),
                representativeModelId = chosen,
                variantIds = uniqueVariants,
                supportedEfforts = efforts
            )
        }
    }

    /**
     * Picks the best real model ID inside `baseOption` for the user's desired effort level.
     */
    fun resolveModelVariantForBase(
        baseOption: AgyBaseModelOption,
        preferredEffort: String?
    ): Pair<String, String> {
        val eff = AgySelectionAndDedupeHelpers.normalizeEffort(preferredEffort)
        val match = baseOption.variantIds.firstOrNull {
            AgySelectionAndDedupeHelpers.extractEmbeddedEffort(it)?.equals(eff, ignoreCase = true) == true
        }
        if (match != null) return match to eff
        val fallback = baseOption.representativeModelId
        val fallbackEff = AgySelectionAndDedupeHelpers.extractEmbeddedEffort(fallback) ?: eff
        return fallback to fallbackEff
    }

    /**
     * Computes real elapsed seconds from a genuine `agy` step/session start timestamp.
     * Never invents or simulates progress percentages.
     */
    fun realElapsedSeconds(startedAtMs: Long, nowMs: Long): Int {
        if (startedAtMs <= 0L || nowMs <= startedAtMs) return 0
        return ((nowMs - startedAtMs) / 1000L).toInt().coerceAtLeast(0)
    }

    /**
     * Resolves the image-generation placeholder card state from real runtime signals.
     * Transitions from `GENERATING` -> `COMPLETED` once a verified image artifact exists.
     */
    fun resolveImageCardState(
        isRunning: Boolean,
        activeStepLabel: String?,
        liveWorkSteps: List<LiveWorkStep>,
        startedAtMs: Long,
        completedArtifact: TaskMediaArtifact?
    ): AgyImageCardState? {
        if (completedArtifact != null && completedArtifact.mediaType == TaskMediaType.IMAGE && completedArtifact.localPath.isNotBlank()) {
            return AgyImageCardState(
                phase = AgyImageCardPhase.COMPLETED,
                startedAtMs = startedAtMs,
                statusLabel = "Image ready",
                completedArtifact = completedArtifact
            )
        }
        if (!isRunning) return null
        val stepTitle = liveWorkSteps.lastOrNull()?.title?.takeIf { it.isNotBlank() }
            ?: activeStepLabel?.takeIf { it.isNotBlank() }
            ?: "Generating image..."
        return AgyImageCardState(
            phase = AgyImageCardPhase.GENERATING,
            startedAtMs = startedAtMs,
            statusLabel = stepTitle,
            completedArtifact = null
        )
    }

    /**
     * Returns true when a running turn is executing an image generation step in `agy`.
     */
    fun isImageGenerationRunning(
        inputMode: TaskInputMode,
        activeStepLabel: String?,
        liveWorkSteps: List<LiveWorkStep>
    ): Boolean {
        if (inputMode == TaskInputMode.GENERATE_IMAGE) return true
        val labelLow = activeStepLabel.orEmpty().lowercase(Locale.ROOT)
        if (labelLow.contains("image-generator") || labelLow.contains("generate_image") || labelLow.contains("creating image") || labelLow.contains("generating image")) {
            return true
        }
        return liveWorkSteps.any { step ->
            val t = step.title.lowercase(Locale.ROOT)
            t.contains("image-generator") || t.contains("generate_image") || t.contains("creating image") || t.contains("generating image")
        }
    }
}
