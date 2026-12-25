package com.venomai.free.brain

import android.content.Context
import android.util.Log
import com.venomai.free.data.live.VoiceIdentityShieldPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

data class ContextWindowStats(
    val activeTurns: Int = 0,
    val compactedTurns: Int = 0,
    val estimatedTokens: Int = 0,
    val serverTotalTokens: Int = 0,
    val serverPromptTokens: Int = 0,
    val serverResponseTokens: Int = 0,
    val triggerTokensBudget: Int = VoiceIdentityShieldPolicy.DEFAULT_COMPRESSION_TRIGGER_TOKENS.toInt(),
    val utilizationPercent: Int = 0,
    val hasValidResumptionHandle: Boolean = false,
    val rollingSummary: String = "",
    val lastCompactedAtMs: Long = 0L
)

/**
 * Smart Context Window Manager for Venom AI (Chat + Gemini Live).
 * - Preserves full text chat history (48 lines) while keeping live window compact (6-8 turns).
 * - Normal setup prompt is NEVER truncated (only length logged); tight-TPM preserves exact original caps.
 * - Redacts OTP/password/PIN/card/IFSC ONLY on persisted summary/transcripts (never corrupts "pin location").
 * - 2-hour Session Resumption handle with API-key/model invalidation & single-shot non-looping fallback.
 * - Tool result head+tail truncation so trailing errors/data are never dropped.
 */
object ContextWindowManager {
    private const val TAG = "ContextWindowManager"
    private const val PREFS_NAME = "venom_context_window_prefs"
    private const val KEY_SAVED_SUMMARY = "saved_rolling_summary"

    const val TIGHT_TPM_SETUP_CHARS: Int = 3_600
    const val DEFAULT_LIVE_WINDOW_TURNS: Int = 8
    const val TIGHT_TPM_WINDOW_TURNS: Int = 6
    const val MAX_ROLLING_SUMMARY_CHARS: Int = 420
    const val MAX_SCREEN_ACTION_HISTORY: Int = 5
    const val DEFAULT_TOOL_RESULT_CHARS: Int = 4_000
    const val FILE_OR_SEARCH_TOOL_RESULT_CHARS: Int = 8_000
    const val SESSION_RESUMPTION_TTL_MS: Long = 2L * 60L * 60L * 1000L

    private val secretKvRegex = Regex(
        "(?i)\\b(otp|one[ -]?time[ -]?password|passcode|password|pwd|mpin|upi[ -]?pin|cvv|cvc|verification[ -]?code|pin(?!\\s+(?:location|loc|code|map|message|chat|post|tab|this|it|kar|karo|bhej)))\\b(?:\\s+(?:is|hai|mera|meri|mere|ka|ki|ke|number|no|code|value|[:=-]))*\\s*[:=-]?\\s*([A-Za-z0-9@#\\$%!*._-]{3,28})"
    )
    private val cardOrBankRegex = Regex("\\b(?:\\d[ -]?){12,19}\\b")
    private val ifscRegex = Regex("\\b[A-Z]{4}0[A-Z0-9]{6}\\b")

    private val _stats = MutableStateFlow(ContextWindowStats())
    val stats: StateFlow<ContextWindowStats> = _stats.asStateFlow()

    @Volatile private var appContextRef: Context? = null
    @Volatile private var cachedRollingSummary: String = ""
    @Volatile private var sessionResumptionHandle: String? = null
    @Volatile private var sessionResumptionSavedAtMs: Long = 0L
    @Volatile private var lastHandleApiKeyHash: Int = 0
    @Volatile private var lastHandleModelId: String = ""
    private val resumeFallbackUsed = AtomicBoolean(false)

    fun init(context: Context) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_SAVED_SUMMARY, "").orEmpty().trim()
        if (saved.isNotEmpty() && cachedRollingSummary.isEmpty()) {
            cachedRollingSummary = redactSensitiveText(saved)
            _stats.value = _stats.value.copy(rollingSummary = cachedRollingSummary)
        }
    }

    fun getSavedSummary(): String = cachedRollingSummary

    fun redactSensitiveText(raw: String): String {
        if (raw.isBlank()) return raw
        var out = secretKvRegex.replace(raw) { mr ->
            val matched = mr.value
            val secretVal = mr.groupValues[2]
            if (secretVal.equals("hai", ignoreCase = true) ||
                secretVal.equals("bhejo", ignoreCase = true) ||
                secretVal.equals("location", ignoreCase = true)
            ) matched else matched.replace(secretVal, "[REDACTED]")
        }
        out = cardOrBankRegex.replace(out, "[REDACTED_NUMBER]")
        out = ifscRegex.replace(out, "[REDACTED_IFSC]")
        return out
    }

    fun truncateToolResult(resultText: String, toolName: String = ""): String {
        val lower = toolName.lowercase()
        val maxChars = if (
            lower.contains("read_file") ||
            lower.contains("search") ||
            lower.contains("web_search") ||
            lower.contains("get_file")
        ) FILE_OR_SEARCH_TOOL_RESULT_CHARS else DEFAULT_TOOL_RESULT_CHARS

        if (resultText.length <= maxChars) return resultText
        val marker = "\n...[omitted ${resultText.length - maxChars} chars]...\n"
        val budget = (maxChars - marker.length).coerceAtLeast(200)
        val headLen = (budget * 0.55f).toInt().coerceAtLeast(100)
        val tailLen = (budget - headLen).coerceAtLeast(100)
        return resultText.take(headLen).trimEnd() + marker + resultText.takeLast(tailLen).trimStart()
    }

    fun prepareSessionResumptionContext(apiKey: String, modelId: String) {
        val keyHash = apiKey.trim().hashCode()
        val normModel = modelId.trim().lowercase()
        if ((lastHandleApiKeyHash != 0 && lastHandleApiKeyHash != keyHash) ||
            (lastHandleModelId.isNotEmpty() && lastHandleModelId != normModel)
        ) {
            clearSessionResumptionHandle()
            resumeFallbackUsed.set(false)
        }
        lastHandleApiKeyHash = keyHash
        lastHandleModelId = normModel
    }

    fun saveSessionResumptionHandle(handle: String?, nowMs: Long = System.currentTimeMillis()) {
        val clean = handle?.trim().orEmpty()
        if (clean.isEmpty()) return
        sessionResumptionHandle = clean
        sessionResumptionSavedAtMs = nowMs
        resumeFallbackUsed.set(false)
        _stats.value = _stats.value.copy(hasValidResumptionHandle = true)
    }

    fun getValidSessionResumptionHandle(nowMs: Long = System.currentTimeMillis()): String? {
        val h = sessionResumptionHandle ?: return null
        if (nowMs - sessionResumptionSavedAtMs > SESSION_RESUMPTION_TTL_MS) {
            clearSessionResumptionHandle()
            return null
        }
        return h
    }

    fun consumeHandleRejectionFallback(): Boolean {
        if (sessionResumptionHandle == null) return false
        clearSessionResumptionHandle()
        return resumeFallbackUsed.compareAndSet(false, true)
    }

    fun clearSessionResumptionHandle() {
        sessionResumptionHandle = null
        sessionResumptionSavedAtMs = 0L
        _stats.value = _stats.value.copy(hasValidResumptionHandle = false)
    }

    fun updateTriggerTokenBudget(triggerTokens: Long?) {
        val safe = (triggerTokens ?: VoiceIdentityShieldPolicy.DEFAULT_COMPRESSION_TRIGGER_TOKENS)
            .toInt()
            .coerceAtLeast(1_000)
        val cur = _stats.value
        val activeTok = if (cur.serverTotalTokens > 0) cur.serverTotalTokens else cur.estimatedTokens
        val pct = ((activeTok * 100) / safe).coerceIn(0, 100)
        _stats.value = cur.copy(triggerTokensBudget = safe, utilizationPercent = pct)
    }

    fun recordServerUsageMetadata(totalTokens: Int, promptTokens: Int = 0, responseTokens: Int = 0) {
        if (totalTokens <= 0) return
        val cur = _stats.value
        val budget = cur.triggerTokensBudget.coerceAtLeast(1_000)
        val pct = ((totalTokens * 100) / budget).coerceIn(0, 100)
        _stats.value = cur.copy(
            serverTotalTokens = totalTokens,
            serverPromptTokens = promptTokens.coerceAtLeast(0),
            serverResponseTokens = responseTokens.coerceAtLeast(0),
            utilizationPercent = pct
        )
    }

    fun assembleSetupPrompt(
        gfPinnedBlock: String,
        pinnedPriorityBlock: String,
        assembledSystemPrompt: String,
        isTightTpm: Boolean
    ): String {
        val combined = gfPinnedBlock + pinnedPriorityBlock + assembledSystemPrompt
        if (isTightTpm && combined.length > TIGHT_TPM_SETUP_CHARS) {
            val gfBudget = gfPinnedBlock.take(1400)
            val pinnedPart = gfBudget + pinnedPriorityBlock.take((2600 - gfBudget.length).coerceAtLeast(1200))
            val remainBudget = (3650 - pinnedPart.length).coerceAtLeast(650)
            return pinnedPart + assembledSystemPrompt.take(remainBudget).trimEnd() +
                "\n[Compact 65K-TPM mode — Priority Rules Pinned]"
        }
        runCatching { Log.i(TAG, "Setup prompt assembled without truncation: length=${combined.length} chars (tightTpm=$isTightTpm)") }
        return combined
    }

    fun compactLiveConversationTurns(
        turns: List<String>,
        isTightTpm: Boolean = false
    ): List<String> {
        val cleanTurns = turns.map { it.trim() }.filter { it.isNotEmpty() }
        val windowSize = if (isTightTpm) TIGHT_TPM_WINDOW_TURNS else DEFAULT_LIVE_WINDOW_TURNS
        if (cleanTurns.size <= windowSize) {
            updateStats(
                activeTurns = cleanTurns.size,
                compactedTurns = 0,
                summary = cachedRollingSummary,
                totalChars = cleanTurns.sumOf { it.length }
            )
            return cleanTurns
        }

        val older = cleanTurns.dropLast(windowSize)
        val recent = cleanTurns.takeLast(windowSize)
        val summary = buildRedactedRollingSummary(older)
        persistSummary(summary)

        val result = buildList {
            if (summary.isNotBlank()) {
                add("System: [Earlier Session Summary] $summary")
            }
            addAll(recent)
        }
        updateStats(
            activeTurns = recent.size,
            compactedTurns = older.size,
            summary = summary,
            totalChars = result.sumOf { it.length }
        )
        return result
    }

    fun parseGoAwaySeconds(timeLeft: String?): Long {
        val clean = timeLeft?.trim()?.lowercase()?.removeSuffix("s")?.trim() ?: return 0L
        return clean.toDoubleOrNull()?.toLong()?.coerceAtLeast(0L) ?: 0L
    }

    suspend fun waitForGoAwaySafeWindow(timeLeft: String?, isBusy: () -> Boolean) {
        val maxWaitMs = parseGoAwaySeconds(timeLeft).minus(2L).coerceIn(0L, 12L) * 1000L
        var waitedMs = 0L
        while (waitedMs < maxWaitMs && isBusy()) {
            kotlinx.coroutines.delay(400L)
            waitedMs += 400L
        }
    }

    fun retainActiveScreenSteps(
        actionHistory: List<String>,
        maxSteps: Int = MAX_SCREEN_ACTION_HISTORY
    ): List<String> {
        val safeCap = maxSteps.coerceIn(3, MAX_SCREEN_ACTION_HISTORY)
        return actionHistory.map { it.trim() }.filter { it.isNotEmpty() }.takeLast(safeCap)
    }

    fun forgetAndStartFresh() {
        cachedRollingSummary = ""
        sessionResumptionHandle = null
        sessionResumptionSavedAtMs = 0L
        lastHandleApiKeyHash = 0
        lastHandleModelId = ""
        resumeFallbackUsed.set(false)
        appContextRef?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.remove(KEY_SAVED_SUMMARY)?.apply()
        _stats.value = ContextWindowStats(triggerTokensBudget = _stats.value.triggerTokensBudget)
    }

    private fun persistSummary(summary: String) {
        if (summary.isBlank()) return
        cachedRollingSummary = summary
        appContextRef?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_SAVED_SUMMARY, summary)?.apply()
    }

    private fun buildRedactedRollingSummary(olderTurns: List<String>): String {
        val snippets = olderTurns.takeLast(8).mapNotNull { line ->
            val cleaned = redactSensitiveText(line)
                .removePrefix("User:")
                .removePrefix("Venom:")
                .removePrefix("Assistant:")
                .trim()
                .replace(Regex("\\s+"), " ")
            if (cleaned.isBlank()) null else cleaned.take(72)
        }
        if (snippets.isEmpty()) return ""
        val joined = snippets.joinToString(" | ")
        return if (joined.length <= MAX_ROLLING_SUMMARY_CHARS) {
            joined
        } else {
            joined.take(MAX_ROLLING_SUMMARY_CHARS - 3).trimEnd() + "..."
        }
    }

    private fun updateStats(
        activeTurns: Int,
        compactedTurns: Int,
        summary: String,
        totalChars: Int
    ) {
        val estTokens = ((totalChars + summary.length) / 4).coerceAtLeast(0)
        val cur = _stats.value
        val activeTok = if (cur.serverTotalTokens > 0) cur.serverTotalTokens else estTokens
        val budget = cur.triggerTokensBudget.coerceAtLeast(1_000)
        val pct = ((activeTok * 100) / budget).coerceIn(0, 100)
        _stats.value = cur.copy(
            activeTurns = activeTurns,
            compactedTurns = compactedTurns,
            estimatedTokens = estTokens,
            utilizationPercent = pct,
            hasValidResumptionHandle = getValidSessionResumptionHandle() != null,
            rollingSummary = summary,
            lastCompactedAtMs = if (compactedTurns > 0) System.currentTimeMillis() else cur.lastCompactedAtMs
        )
    }
}
